package com.yun.chatapp.modules.WebSocketChat.consumer;

import com.yun.chatapp.common.config.RabbitMQConfig;
import com.yun.chatapp.common.model.ChatType;
import com.yun.chatapp.common.model.Message;
import com.yun.chatapp.modules.WebSocketChat.ChatHandler;
import com.yun.chatapp.modules.WebSocketChat.netty.ChatHandlerNetty;
import com.yun.chatapp.modules.group.model.GroupMessage;
import com.yun.chatapp.modules.group.model.GroupReadEvent;
import com.yun.chatapp.modules.group.service.GroupMessageService;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitHandler;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
/** chat.group.q 同时承载 GroupMessage 与 GroupReadEvent，按载荷类型分发到不同 @RabbitHandler。 */
@RabbitListener(queues = RabbitMQConfig.QUEUE_GROUP, containerFactory = "rabbitListenerContainerFactory")
public class GroupMessageConsumer {

    private final GroupMessageService groupMessageService;
    /** Spring WebSocket 推送栈：websocket.spring.enable=true 时才注入，默认关闭则跳过该栈的推送 */
    private final Optional<ChatHandler> springWsHandler;

    @RabbitHandler
    public void onGroupMessage(GroupMessage saved) {
        Message push = Message.builder()
                .type(ChatHandlerNetty.MSG_TYPE_CHAT)
                .chatType(ChatType.GROUP.code())
                .groupId(saved.getGroupId())
                .senderId(saved.getSenderId())
                .msgType(saved.getMsgType())
                .content(saved.getContent())
                .audio(saved.getAudio())
                .audioDuration(saved.getAudioDuration())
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

    @RabbitHandler
    public void onGroupReadEvent(GroupReadEvent readEvent) {
        Message push = Message.builder()
                .type(ChatHandlerNetty.MSG_TYPE_READ)
                .chatType(ChatType.GROUP.code())
                .groupId(readEvent.groupId())
                .senderId(readEvent.fromUserId())
                .data(readEvent)
                .build();
        // 已读事件推送给群内其他成员：对方在群聊页时，据此实时更新最后一条消息的已读人数
        Long fromUserId = readEvent.fromUserId();
        List<Long> memberIds = groupMessageService.listMemberIds(readEvent.groupId())
                .stream()
                .filter(id -> !id.equals(fromUserId))
                .toList();
        ChatHandlerNetty.pushToUsers(memberIds, push);
        springWsHandler.ifPresent(h -> h.pushToUsers(memberIds, push));
        log.info("收到群已读事件: groupId={}, fromUserId={}, lastMsgId={}",
                readEvent.groupId(), readEvent.fromUserId(), readEvent.lastMsgId());
    }
}