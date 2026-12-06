package com.yun.chatapp.websocket.rabbit;

import com.yun.chatapp.common.config.RabbitMQConfig;
import com.yun.chatapp.common.model.ChatType;
import com.yun.chatapp.common.model.Message;
import com.yun.chatapp.common.model.MessageReadEvent;
import com.yun.chatapp.common.model.PrivateMessage;
import com.yun.chatapp.websocket.netty.ChatHandlerNetty;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitHandler;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * 私聊消息消费端：订阅 chat.user.q（与拆分前同队列、同契约），
 * 把 relation-service 发布的 PrivateMessage / MessageReadEvent 推送给在线用户。
 * 替换拆机前 backend 的 PrivateMessageConsumer，成为唯一消费该队列的推送方。
 */
@Slf4j
@Component
@RabbitListener(queues = RabbitMQConfig.QUEUE_USER, containerFactory = "rabbitListenerContainerFactory")
public class PrivateMessageConsumer {

    @RabbitHandler
    public void onPrivateMessage(PrivateMessage saved) {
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
        // 只推接收方；发送方已在前端本地乐观更新（刷新页面时按历史消息重新拉取）
        ChatHandlerNetty.pushToUser(saved.getToUserId(), push);
    }

    @RabbitHandler
    public void onReadEvent(MessageReadEvent readEvent) {
        Message push = Message.builder()
                .type(ChatHandlerNetty.MSG_TYPE_READ)
                .chatType(ChatType.USER.code())
                .senderId(readEvent.fromUserId())
                .toUserId(readEvent.toUserId())
                .data(readEvent)
                .build();
        // 已读回执推给接收方：让对方把自己发出去且 seq <= lastMsgId 的消息标记为已读
        ChatHandlerNetty.pushToUser(readEvent.toUserId(), push);
        log.info("收到私聊已读事件: from={}, to={}, lastMsgId={}", readEvent.fromUserId(), readEvent.toUserId(), readEvent.lastMsgId());
    }
}