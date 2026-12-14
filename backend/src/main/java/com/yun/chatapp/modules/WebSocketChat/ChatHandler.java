package com.yun.chatapp.modules.WebSocketChat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yun.chatapp.common.hadndler.BusinessException;
import com.yun.chatapp.common.model.ChatType;
import com.yun.chatapp.common.model.Message;
import jakarta.annotation.PostConstruct;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

/**
 * Spring WebSocket 推送栈：本服务唯一的 WSS 实现，作为 MQ 消费者的推送目标，不接收聊天上送。
 * 默认关闭（websocket.spring.enable=false）；开启 local 自包含模式时置 true，
 * 由本服务 consumer 消费 MQ 后推给这里维护的在线连接。
 * 常规部署走独立的 netty-service，本类不启用。
 */
@Component
@ConditionalOnProperty(prefix = "websocket.spring", name = "enable", havingValue = "true", matchIfMissing = false)
@Slf4j
@RequiredArgsConstructor
public class ChatHandler extends TextWebSocketHandler {

    /** 消息信封类型：聊天消息 */
    public static final String MSG_TYPE_CHAT = "CHAT";

    /** 消息信封类型：已读回执 */
    public static final String MSG_TYPE_READ = "READ";

    /** 消息信封类型：通知（好友申请等） */
    public static final String MSG_TYPE_NOTICE = "NOTICE";

    /** 消息信封类型：心跳 Ping */
    public static final String MSG_TYPE_PING = "PING";

    /** 消息信封类型：心跳 Pong 响应 */
    public static final String MSG_TYPE_PONG = "PONG";

    /** 心跳契约：超过该时长未收到任何消息，服务端主动切断连接（= 前端 PING 间隔 25s * 3 + 余量） */
    private static final long IDLE_TIMEOUT_MS = 90_000;

    /** 扫描空闲连接的周期 */
    private static final long IDLE_SCAN_INTERVAL_MS = 30_000;

    // 在线连接表：userId -> session（一个用户只保留一条最新连接）
    private static final ConcurrentHashMap<Long, WebSocketSession> SESSIONS = new ConcurrentHashMap<>();

    // 最近活跃时间表：userId -> 最后收到消息的时间戳
    private static final ConcurrentHashMap<Long, Long> LAST_ACTIVE = new ConcurrentHashMap<>();

    private static final ScheduledExecutorService IDLE_SCANNER = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "ws-idle-scanner");
        t.setDaemon(true);
        return t;
    });

    private final ObjectMapper objectMapper;

    @PostConstruct
    public void startIdleScanner() {
        IDLE_SCANNER.scheduleWithFixedDelay(this::closeIdleSessions, IDLE_SCAN_INTERVAL_MS, IDLE_SCAN_INTERVAL_MS, TimeUnit.MILLISECONDS);
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        Long userId = currentUserId(session);
        WebSocketSession old = SESSIONS.put(userId, session);
        if (old != null && old.isOpen()) {
            try {
                old.close();
            } catch (Exception e) {
                log.warn("关闭旧连接失败, userId={}", userId, e);
            }
        }
        touch(userId);
        log.info("用户 {} 上线，当前在线 {} 人", userId, SESSIONS.size());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        Long userId = currentUserId(session);
        // 只移除自己的连接，且仅当确实移除了自己的连接时，才清理活跃时间，
        // 避免旧连接被新连接顶替关闭时，误删新连接的 LAST_ACTIVE 记录
        boolean removed = SESSIONS.remove(userId, session);
        if (removed) {
            LAST_ACTIVE.remove(userId);
        }
        log.info("用户 {} 下线，当前在线 {} 人", userId, SESSIONS.size());
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        Long userId = currentUserId(session);
        Message req;
        try {
            req = objectMapper.readValue(message.getPayload(), Message.class);
        } catch (Exception e) {
            sendError(session, "消息格式错误");
            return;
        }

        try {
            touch(userId);

            // 心跳：响应 PING，刷新活跃时间，不进入业务路由
            if (MSG_TYPE_PING.equals(req.type())) {
                sendPong(session);
                return;
            }

            if (!MSG_TYPE_CHAT.equals(req.type())) {
                sendError(session, "不支持的消息类型: " + req.type());
                return;
            }
            ChatType chatType = ChatType.from(req.chatType());
            if (chatType == null) {
                sendError(session, "不支持的会话类型: " + req.chatType());
                return;
            }
            // 聊天发送统一走 HTTP + MQ，这里只做推送不做转发
            switch (chatType) {
                case USER -> sendError(session, "私聊消息请通过 HTTP 接口发送");
                case GROUP -> sendError(session, "群聊消息请通过 HTTP 接口发送");
                case NOTICE -> sendError(session, "通知由服务端推送，无需客户端发送");
            }
        } catch (BusinessException e) {
            sendError(session, e.getMessage());
        } catch (Exception e) {
            log.error("处理消息失败, userId={}, payload={}", userId, message.getPayload(), e);
            sendError(session, "服务器内部错误");
        }
    }

    /** 消费者回调：推送给单个用户 */
    public void pushToUser(Long userId, Message msg) {
        WebSocketSession target = SESSIONS.get(userId);
        if (target != null && target.isOpen()) {
            try {
                target.sendMessage(new TextMessage(objectMapper.writeValueAsString(msg)));
            } catch (Exception e) {
                log.warn("推送失败, userId={}", userId, e);
            }
        }
    }

    /** 消费者回调：批量推送给多个用户 */
    public void pushToUsers(Collection<Long> userIds, Message msg) {
        if (userIds == null) return;
        for (Long userId : userIds) {
            pushToUser(userId, msg);
        }
    }

    /** 刷新用户最近活跃时间 */
    private void touch(Long userId) {
        LAST_ACTIVE.put(userId, System.currentTimeMillis());
    }

    /** 心跳响应：回一个 PONG 信封 */
    private void sendPong(WebSocketSession session) {
        if (session == null || !session.isOpen()) {
            return;
        }
        try {
            Message pong = Message.builder().type(MSG_TYPE_PONG).build();
            session.sendMessage(new TextMessage(objectMapper.writeValueAsString(pong)));
        } catch (Exception e) {
            log.warn("发送 PONG 失败", e);
        }
    }

    /** 定时扫描：超过哄约阈值未收到任何消息的连接，后端主动切断 */
    private void closeIdleSessions() {
        long now = System.currentTimeMillis();
        for (Map.Entry<Long, Long> entry : LAST_ACTIVE.entrySet()) {
            Long userId = entry.getKey();
            if (now - entry.getValue() < IDLE_TIMEOUT_MS) {
                continue;
            }
            WebSocketSession session = SESSIONS.get(userId);
            if (session != null && session.isOpen()) {
                try {
                    session.close(new CloseStatus(1001, "idle timeout"));
                } catch (Exception e) {
                    log.warn("关闭空闲连接失败, userId={}", userId, e);
                }
            }
            // afterConnectionClosed 里会清理 SESSIONS/LAST_ACTIVE，这里兜底防漏
            LAST_ACTIVE.remove(userId, entry.getValue());
        }
    }

    private void sendError(WebSocketSession session, String msg) {
        if (session == null || !session.isOpen()) {
            return;
        }
        try {
            Message error = Message.builder().type("ERROR").data(msg).build();
            session.sendMessage(new TextMessage(objectMapper.writeValueAsString(error)));
        } catch (Exception e) {
            log.warn("发送错误消息失败", e);
        }
    }

    private Long currentUserId(WebSocketSession session) {
        return Long.valueOf((String) session.getAttributes().get("userId"));
    }
}