package com.yun.chatapp.modules.WebSocketChat;

import com.yun.chatapp.common.config.RabbitMQConfig;
import com.yun.chatapp.common.model.ChatType;
import com.yun.chatapp.common.model.Message;
import com.yun.chatapp.modules.WebSocketChat.netty.ChatHandlerNetty;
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
    public void onPrivateMessage(PrivateMessage saved) {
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