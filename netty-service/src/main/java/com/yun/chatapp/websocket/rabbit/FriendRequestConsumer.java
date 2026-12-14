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
 * 好友申请通知消费端：订阅 chat.notice.q。
 * 兼容单机版 FriendRequest 与微服务版 FriendRequestNotice 两套契约。
 */
@Slf4j
@Component
@RabbitListener(queues = RabbitMQConfig.QUEUE_NOTICE, containerFactory = "rabbitListenerContainerFactory")
public class FriendRequestConsumer {

    /** 微服务版好友申请（relation-service 发布） */
    @RabbitHandler
    public void onFriendRequestMs(com.yun.chatapp.common.model.FriendRequestNotice notice) {
        Message push = Message.builder()
                .type(ChatHandlerNetty.MSG_TYPE_NOTICE)
                .chatType(ChatType.NOTICE.code())
                .senderId(notice.fromUserId())
                .toUserId(notice.toUserId())
                .data(notice)
                .build();
        ChatHandlerNetty.pushToUser(notice.toUserId(), push);
        log.info("好友申请通知推送完成: from={}, to={}", notice.fromUserId(), notice.toUserId());
    }

    /** 单机版好友申请（backend 发布） */
    @RabbitHandler
    public void onFriendRequestLocal(com.yun.chatapp.modules.friend.model.FriendRequest request) {
        Message push = Message.builder()
                .type(ChatHandlerNetty.MSG_TYPE_NOTICE)
                .chatType(ChatType.NOTICE.code())
                .senderId(request.getFromUserId())
                .toUserId(request.getToUserId())
                .data(request)
                .build();
        ChatHandlerNetty.pushToUser(request.getToUserId(), push);
        log.info("好友申请通知推送完成: from={}, to={}", request.getFromUserId(), request.getToUserId());
    }
}
