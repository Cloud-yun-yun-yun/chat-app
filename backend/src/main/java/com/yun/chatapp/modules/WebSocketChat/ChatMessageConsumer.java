package com.yun.chatapp.modules.WebSocketChat;

import com.yun.chatapp.common.config.RabbitMQConfig;
import com.yun.chatapp.common.model.ChatType;
import com.yun.chatapp.common.model.Message;
import com.yun.chatapp.modules.WebSocketChat.netty.ChatHandlerNetty;
import com.yun.chatapp.modules.friend.model.MessageReadEvent;
import com.yun.chatapp.modules.friend.model.PrivateMessage;
import com.yun.chatapp.modules.group.model.GroupMessage;
import com.yun.chatapp.modules.group.service.GroupMessageService;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ChatMessageConsumer {

    private final GroupMessageService groupMessageService;
    /** Spring WebSocket 推送栈：websocket.spring.enable=true 时才注入，默认关闭则跳过该栈的推送 */
    private final Optional<ChatHandler> springWsHandler;

    @RabbitListener(queues = RabbitMQConfig.QUEUE_USER)
    public void onPrivateMessage(Object payload) {
        if (payload instanceof PrivateMessage saved) {
            pushPrivate(saved);
            return;
        }
        if (payload instanceof MessageReadEvent readEvent) {
            pushRead(readEvent);
            return;
        }
        log.warn("chat.user 队列收到未知消息类型: {}", payload == null ? null : payload.getClass());
    }

    private void pushRead(MessageReadEvent readEvent) {
        Message push = Message.builder()
                .type(ChatHandlerNetty.MSG_TYPE_READ)
                .chatType(ChatType.USER.code())
                .senderId(readEvent.fromUserId())
                .toUserId(readEvent.toUserId())
                .data(readEvent)
                .build();
        // 已读回执推给发送方：让对方把自己发出去且 id <= lastMsgId 的消息标记为已读
        ChatHandlerNetty.pushToUser(readEvent.toUserId(), push);
        springWsHandler.ifPresent(h -> h.pushToUser(readEvent.toUserId(), push));
        log.info("收到私聊已读事件: from={}, to={}, lastMsgId={}", readEvent.fromUserId(), readEvent.toUserId(), readEvent.lastMsgId());
    }

    private void pushPrivate(PrivateMessage saved) {
        Message push = Message.builder()
                .type(ChatHandlerNetty.MSG_TYPE_CHAT)
                .chatType(ChatType.USER.code())
                .senderId(saved.getFromUserId())
                .toUserId(saved.getToUserId())
                .content(saved.getContent())
                .data(saved)
                .build();
        // 只推接收方；发送方已在前端本地乐观更新（刷新页面时按历史消息重新拉取）
        ChatHandlerNetty.pushToUser(saved.getToUserId(), push);
        springWsHandler.ifPresent(h -> h.pushToUser(saved.getToUserId(), push));
    }

    @RabbitListener(queues = RabbitMQConfig.QUEUE_GROUP)
    public void onGroupMessage(GroupMessage saved) {
        Message push = Message.builder()
                .type(ChatHandlerNetty.MSG_TYPE_CHAT)
                .chatType(ChatType.GROUP.code())
                .groupId(saved.getGroupId())
                .senderId(saved.getSenderId())
                .content(saved.getContent())
                .data(saved)
                .build();
        // 推送给除发送者外的群成员；发送方本地上行已乐观插入
        // 注意：listMemberIds 返回的是不可变 List（Stream.toList），不能用 remove，用流过滤生成接收方列表
        Long senderId = saved.getSenderId();
        List<Long> memberIds = groupMessageService.listMemberIds(saved.getGroupId())
                .stream()
                .filter(id -> !id.equals(senderId))
                .toList();
        ChatHandlerNetty.pushToUsers(memberIds, push);
        springWsHandler.ifPresent(h -> h.pushToUsers(memberIds, push));
    }
}