package com.yun.chatapp.modules.WebSocketChat.consumer;

import com.yun.chatapp.common.config.RabbitMQConfig;
import com.yun.chatapp.common.model.ChatType;
import com.yun.chatapp.common.model.Message;
import com.yun.chatapp.modules.WebSocketChat.ChatHandler;
import com.yun.chatapp.modules.friend.model.MessageReadEvent;
import com.yun.chatapp.modules.friend.model.PrivateMessage;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitHandler;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@ConditionalOnProperty(prefix = "chat.push", name = "mode", havingValue = "local")
@RequiredArgsConstructor
/** chat.user.q 同时承载 PrivateMessage 与 MessageReadEvent，按载荷类型分发到不同 @RabbitHandler。
 *  仅 local 自包含模式注册；默认 external 下停用，避免与独立 netty-service 抢消费。 */
@RabbitListener(queues = RabbitMQConfig.QUEUE_USER, containerFactory = "rabbitListenerContainerFactory")
public class PrivateMessageConsumer {

    /** Spring WebSocket 推送栈：websocket.spring.enable=true 时才注入，默认关闭则跳过该栈的推送 */
    private final Optional<ChatHandler> springWsHandler;

    @RabbitHandler
    public void onPrivateMessage(PrivateMessage saved) {
        Message push = Message.builder()
                .type(ChatHandler.MSG_TYPE_CHAT)
                .chatType(ChatType.USER.code())
                .senderId(saved.getFromUserId())
                .toUserId(saved.getToUserId())
                .msgType(saved.getMsgType())
                .content(saved.getContent())
                .audio(saved.getAudio())
                .audioDuration(saved.getAudioDuration())
                .image(saved.getImage())
                .fileName(saved.getFileName())
                .file(saved.getFile())
                .fileSize(saved.getFileSize())
                .data(saved)
                .build();
        // 只推接收方；发送方已在前端本地乐观更新（刷新页面时按历史消息重新拉取）
        springWsHandler.ifPresent(h -> h.pushToUser(saved.getToUserId(), push));
    }

    @RabbitHandler
    public void onReadEvent(MessageReadEvent readEvent) {
        Message push = Message.builder()
                .type(ChatHandler.MSG_TYPE_READ)
                .chatType(ChatType.USER.code())
                .senderId(readEvent.fromUserId())
                .toUserId(readEvent.toUserId())
                .data(readEvent)
                .build();
        // 已读回执推给接收方：让对方把自己发出去且 id <= lastMsgId 的消息标记为已读
        springWsHandler.ifPresent(h -> h.pushToUser(readEvent.toUserId(), push));
        log.info("收到私聊已读事件: from={}, to={}, lastMsgId={}", readEvent.fromUserId(), readEvent.toUserId(), readEvent.lastMsgId());
    }
}