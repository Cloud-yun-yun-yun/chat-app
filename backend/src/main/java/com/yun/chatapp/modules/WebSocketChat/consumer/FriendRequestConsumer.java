package com.yun.chatapp.modules.WebSocketChat.consumer;

import com.yun.chatapp.common.config.RabbitMQConfig;
import com.yun.chatapp.common.model.ChatType;
import com.yun.chatapp.common.model.Message;
import com.yun.chatapp.modules.WebSocketChat.ChatHandler;
import com.yun.chatapp.modules.WebSocketChat.netty.ChatHandlerNetty;
import com.yun.chatapp.modules.friend.model.FriendRequest;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitHandler;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
/** chat.notice.q 承载好友申请通知，消费后推送实时提醒给接收方。 */
@RabbitListener(queues = RabbitMQConfig.QUEUE_NOTICE, containerFactory = "rabbitListenerContainerFactory")
public class FriendRequestConsumer {

    /** Spring WebSocket 推送栈：websocket.spring.enable=true 时才注入，默认关闭则跳过该栈的推送 */
    private final Optional<ChatHandler> springWsHandler;

    @RabbitHandler
    public void onFriendRequest(FriendRequest request) {
        Message push = Message.builder()
                .type(ChatHandlerNetty.MSG_TYPE_NOTICE)
                .chatType(ChatType.NOTICE.code())
                .senderId(request.getFromUserId())
                .toUserId(request.getToUserId())
                .msgType(null)
                .data(request)
                .build();
        // 好友申请实时提醒只推给接收方
        ChatHandlerNetty.pushToUser(request.getToUserId(), push);
        springWsHandler.ifPresent(h -> h.pushToUser(request.getToUserId(), push));
        log.info("好友申请通知推送完成: from={}, to={}", request.getFromUserId(), request.getToUserId());
    }
}