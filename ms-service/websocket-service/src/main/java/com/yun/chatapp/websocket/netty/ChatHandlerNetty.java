package com.yun.chatapp.websocket.netty;

import com.yun.chatapp.common.hadndler.BusinessException;
import com.yun.chatapp.common.model.ChatType;
import com.yun.chatapp.common.model.Message;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.handler.codec.http.websocketx.WebSocketServerProtocolHandler;
import io.netty.handler.timeout.IdleState;
import io.netty.handler.timeout.IdleStateEvent;
import io.netty.util.AttributeKey;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.util.Collection;
import java.util.concurrent.ConcurrentHashMap;


@Slf4j
@RequiredArgsConstructor
public class ChatHandlerNetty extends SimpleChannelInboundHandler<Message> {
    public static final String USER_ID = "USER_ID";
    public static final String REGISTERED = "WS_REGISTERED";
    public static final String TOKEN_PREFIX = "login:token:";

    public static final String MSG_TYPE_CHAT = "CHAT";
    public static final String MSG_TYPE_READ = "READ";
    public static final String MSG_TYPE_NOTICE = "NOTICE";
    public static final String MSG_TYPE_PING = "PING";
    public static final String MSG_TYPE_PONG = "PONG";

    private static final AttributeKey<Long> USER_ID_KEY = AttributeKey.valueOf(USER_ID);
    private static final AttributeKey<Boolean> REGISTERED_KEY = AttributeKey.valueOf(REGISTERED);
    private static final ConcurrentHashMap<Long, Channel> CHANNELS = new ConcurrentHashMap<>();

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, Message req) {
        Channel ch = ctx.channel();
        registerOnce(ch);
        Long userId = ch.attr(USER_ID_KEY).get();
        if (userId == null) { ch.close(); return; }

        if (MSG_TYPE_PING.equals(req.type())) {
            send(ctx, Message.builder().type(MSG_TYPE_PONG).build());
            return;
        }
        if (!MSG_TYPE_CHAT.equals(req.type())) {
            sendError(ctx, "不支持的消息类型: " + req.type());
            return;
        }
        ChatType chatType = ChatType.from(req.chatType());
        if (chatType == null) {
            sendError(ctx, "不支持的会话类型: " + req.chatType());
            return;
        }
        try{
            switch (chatType) {
                case USER -> sendError(ctx, "私聊消息请通过 HTTP 接口发送");
                case GROUP -> sendError(ctx, "群聊消息请通过 HTTP 接口发送");
                case NOTICE -> sendError(ctx, "通知由服务端推送，无需客户端发送");
            }
        } catch (BusinessException e) {
            sendError(ctx, e.getMessage());
        } catch (Exception e) {
            log.error("处理消息失败, userId={}, req={}", userId, req, e);
            sendError(ctx, "服务器内部错误");
        }
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) {
        Channel ch = ctx.channel();
        Long userId = ch.attr(USER_ID_KEY).get();
        if (userId != null && CHANNELS.remove(userId, ch)) {
            log.info("用户 {} 下线，当前在线 {} 人", userId, CHANNELS.size());
        }
    }

    @Override
    public void userEventTriggered(ChannelHandlerContext ctx, Object evt) throws Exception {
        if (evt instanceof WebSocketServerProtocolHandler.HandshakeComplete) {
            // 握手完成即注册在线表，不等客户端第一条消息。
            // WsAuthHandler 已在握手阶段写入 USER_ID；此处注册后，新登录用户立即具备接收推送能力，
            // 消除原先等 25s 首心跳期间被 pushToUser 静默丢消息的窗口。
            registerOnce(ctx.channel());
        } else if (evt instanceof IdleStateEvent e && e.state() == IdleState.READER_IDLE) {
            log.info("连接空闲超时，主动断开, channel={}", ctx.channel().id());
            ctx.channel().close();
        } else {
            super.userEventTriggered(ctx, evt);
        }
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        log.warn("WS 连接异常, channel={}", ctx.channel().id(), cause);
        ctx.channel().close();
    }

    private void registerOnce(Channel ch){
        if (!ch.attr(REGISTERED_KEY).compareAndSet(null, true)) return;
        Long userId = ch.attr(USER_ID_KEY).get();
        if (userId == null) { ch.close(); return; }
        Channel old = CHANNELS.put(userId, ch);
        if (old != null && old != ch && old.isActive()) {
            log.info("用户 {} 新连接上线，关闭旧连接", userId);
            old.close();
        }
        log.info("用户 {} 上线，当前在线 {} 人", userId, CHANNELS.size());
    }

    private void send(ChannelHandlerContext ctx, Message msg){
        Channel ch = ctx.channel();
        if(ch.isActive()) ch.writeAndFlush(msg);
    }

    private void sendError(ChannelHandlerContext ctx, String msg) {
        send(ctx, Message.builder().type("ERROR").data(msg).build());
    }

    public static void pushToUsers(Collection<Long> userIds, Message msg) {
        if (userIds == null) return;
        for (Long userId : userIds) pushToUser(userId, msg);
    }

    public static void pushToUser(Long userId, Message msg){
        if (userId == null) return;
        Channel ch = CHANNELS.get(userId);
        if (ch!=null && ch.isActive()){
            ch.writeAndFlush(msg).addListener(f -> {
                if (!f.isSuccess()) log.warn("推送失败, userId={}", userId, f.cause());
            });
        }
    }
}