package com.yun.chatapp.websocket.rabbit;

import com.yun.chatapp.common.config.RabbitMQConfig;
import com.yun.chatapp.common.model.ChatType;
import com.yun.chatapp.common.model.FriendRequestNotice;
import com.yun.chatapp.common.model.Message;
import com.yun.chatapp.websocket.netty.ChatHandlerNetty;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitHandler;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * 好友申请通知消费端：订阅 chat.notice.q，把 relation-service 发布的
 * FriendRequestNotice 推送给接收方，用于通讯录"新的朋友"红点与角标实时刷新。
 */
@Slf4j
@Component
@RabbitListener(queues = RabbitMQConfig.QUEUE_NOTICE, containerFactory = "rabbitListenerContainerFactory")
public class FriendRequestConsumer {

    @RabbitHandler
    public void onFriendRequest(FriendRequestNotice notice) {
        Message push = Message.builder()
                .type(ChatHandlerNetty.MSG_TYPE_NOTICE)
                .chatType(ChatType.NOTICE.code())
                .senderId(notice.fromUserId())
                .toUserId(notice.toUserId())
                .msgType(null)
                .data(notice)
                .build();
        // 好友申请实时提醒只推给接收方
        ChatHandlerNetty.pushToUser(notice.toUserId(), push);
        log.info("好友申请通知推送完成: from={}, to={}", notice.fromUserId(), notice.toUserId());
    }
}