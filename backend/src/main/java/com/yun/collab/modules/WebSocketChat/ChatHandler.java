package com.yun.collab.modules.WebSocketChat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yun.collab.common.hadndler.BusinessException;
import com.yun.collab.modules.WebSocketChat.model.ChatType;
import com.yun.collab.modules.WebSocketChat.model.WsMessage;
import com.yun.collab.modules.friend.model.PrivateMessage;
import com.yun.collab.modules.friend.service.PrivateMessageService;
import com.yun.collab.modules.group.model.GroupMessage;
import com.yun.collab.modules.group.service.GroupMessageService;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

@Component
@Slf4j
@RequiredArgsConstructor
public class ChatHandler extends TextWebSocketHandler {

    /** 消息信封类型：聊天消息 */
    public static final String MSG_TYPE_CHAT = "CHAT";

    // 在线连接表：userId -> session（一个用户只保留一条最新连接）
    private static final ConcurrentHashMap<Long, WebSocketSession> SESSIONS = new ConcurrentHashMap<>();

    private final ObjectMapper objectMapper;
    private final GroupMessageService groupMessageService;
    private final PrivateMessageService privateMessageService;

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
        log.info("用户 {} 上线，当前在线 {} 人", userId, SESSIONS.size());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        Long userId = currentUserId(session);
        // 只移除自己的连接，避免误删同用户的新连接
        SESSIONS.remove(userId, session);
        log.info("用户 {} 下线，当前在线 {} 人", userId, SESSIONS.size());
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        Long userId = currentUserId(session);
        WsMessage req;
        try {
            req = objectMapper.readValue(message.getPayload(), WsMessage.class);
        } catch (Exception e) {
            sendError(session, "消息格式错误");
            return;
        }

        try {
            if (!MSG_TYPE_CHAT.equals(req.type())) {
                sendError(session, "不支持的消息类型: " + req.type());
                return;
            }
            ChatType chatType = ChatType.from(req.chatType());
            if (chatType == null) {
                sendError(session, "不支持的会话类型: " + req.chatType());
                return;
            }
            switch (chatType) {
                case GROUP -> handleGroupChat(userId, req);
                case USER -> handlePrivateChat(userId, req);
                case NOTICE -> sendError(session, "通知由服务端推送，无需客户端发送");
            }
        } catch (BusinessException e) {
            sendError(session, e.getMessage());
        } catch (Exception e) {
            log.error("处理消息失败, userId={}, payload={}", userId, message.getPayload(), e);
            sendError(session, "服务器内部错误");
        }
    }

    /**
     * 群聊：落库后，由后端判断"该群的成员"，仅推送给在线成员。
     */
    private void handleGroupChat(Long userId, WsMessage req) throws Exception {
        GroupMessage saved = groupMessageService.saveGroupMessage(userId, req.groupId(), req.content());

        WsMessage push = WsMessage.builder()
                .type(MSG_TYPE_CHAT)
                .chatType(ChatType.GROUP.code())
                .groupId(saved.getGroupId())
                .data(saved)
                .build();
        String payload = objectMapper.writeValueAsString(push);

        List<Long> memberIds = groupMessageService.listMemberIds(saved.getGroupId());
        for (Long memberId : memberIds) {
            WebSocketSession target = SESSIONS.get(memberId);
            if (target != null && target.isOpen()) {
                target.sendMessage(new TextMessage(payload));
            }
        }
    }

    /**
     * 私聊：落库后，只推送给目标用户（同时回声给发送者，保证发送端正常渲染）。
     */
    private void handlePrivateChat(Long userId, WsMessage req) throws Exception {
        PrivateMessage saved = privateMessageService.savePrivateMessage(userId, req.toUserId(), req.content());

        WsMessage push = WsMessage.builder()
                .type(MSG_TYPE_CHAT)
                .chatType(ChatType.USER.code())
                .toUserId(saved.getToUserId())
                .data(saved)
                .build();
        String payload = objectMapper.writeValueAsString(push);

        pushToUser(userId, payload);
        pushToUser(saved.getToUserId(), payload);
    }

    private void pushToUser(Long userId, String payload) {
        WebSocketSession target = SESSIONS.get(userId);
        if (target != null && target.isOpen()) {
            try {
                target.sendMessage(new TextMessage(payload));
            } catch (Exception e) {
                log.warn("推送失败, userId={}", userId, e);
            }
        }
    }

    private void sendError(WebSocketSession session, String msg) {
        if (session == null || !session.isOpen()) {
            return;
        }
        try {
            WsMessage error = WsMessage.builder().type("ERROR").data(msg).build();
            session.sendMessage(new TextMessage(objectMapper.writeValueAsString(error)));
        } catch (Exception e) {
            log.warn("发送错误消息失败", e);
        }
    }

    private Long currentUserId(WebSocketSession session) {
        return Long.valueOf((String) session.getAttributes().get("userId"));
    }
}