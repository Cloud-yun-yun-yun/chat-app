package com.yun.chatapp.websocket.rabbit;

import com.yun.chatapp.common.config.RabbitMQConfig;
import com.yun.chatapp.common.model.ChatType;
import com.yun.chatapp.common.model.Message;
import com.yun.chatapp.websocket.netty.ChatHandlerNetty;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitHandler;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * 私聊消息消费端：订阅 chat.user.q。
 * 同时兼容单机版（modules.friend.model）与微服务版（common.model）两套契约，
 * 靠 __TypeId__ 还原的对象类型分发到对应 @RabbitHandler 重载，统一构造成 Message 信封推送。
 */
@Slf4j
@Component
@RabbitListener(queues = RabbitMQConfig.QUEUE_USER, containerFactory = "rabbitListenerContainerFactory")
public class PrivateMessageConsumer {

    /** 微服务版私聊消息（relation-service 发布） */
    @RabbitHandler
    public void onPrivateMessageMs(com.yun.chatapp.common.model.PrivateMessage saved) {
        Message push = Message.builder()
                .type(ChatHandlerNetty.MSG_TYPE_CHAT)
                .chatType(ChatType.USER.code())
                .senderId(saved.getFromUserId())
                .toUserId(saved.getToUserId())
                .msgType(saved.getMsgType())
                .content(saved.getContent())
                .audio(saved.getAudio())
                .audioDuration(saved.getAudioDuration())
                .data(saved)
                .build();
        ChatHandlerNetty.pushToUser(saved.getToUserId(), push);
    }

    /** 单机版私聊消息（backend 发布） */
    @RabbitHandler
    public void onPrivateMessageLocal(com.yun.chatapp.modules.friend.model.PrivateMessage saved) {
        Message push = Message.builder()
                .type(ChatHandlerNetty.MSG_TYPE_CHAT)
                .chatType(ChatType.USER.code())
                .senderId(saved.getFromUserId())
                .toUserId(saved.getToUserId())
                .msgType(saved.getMsgType())
                .content(saved.getContent())
                .audio(saved.getAudio())
                .audioDuration(saved.getAudioDuration())
                .data(saved)
                .build();
        ChatHandlerNetty.pushToUser(saved.getToUserId(), push);
    }

    /** 微服务版已读事件 */
    @RabbitHandler
    public void onReadEventMs(com.yun.chatapp.common.model.MessageReadEvent e) {
        pushRead(e.fromUserId(), e.toUserId(), e.lastMsgId(), e);
    }

    /** 单机版已读事件 */
    @RabbitHandler
    public void onReadEventLocal(com.yun.chatapp.modules.friend.model.MessageReadEvent e) {
        pushRead(e.fromUserId(), e.toUserId(), e.lastMsgId(), e);
    }

    private void pushRead(Long from, Long to, Long lastMsgId, Object payload) {
        Message push = Message.builder()
                .type(ChatHandlerNetty.MSG_TYPE_READ)
                .chatType(ChatType.USER.code())
                .senderId(from)
                .toUserId(to)
                .data(payload)
                .build();
        ChatHandlerNetty.pushToUser(to, push);
        log.info("收到私聊已读事件: from={}, to={}, lastMsgId={}", from, to, lastMsgId);
    }
}
