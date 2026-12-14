package com.yun.chatapp.websocket.rabbit;

import com.yun.chatapp.common.config.RabbitMQConfig;
import com.yun.chatapp.common.model.ChatType;
import com.yun.chatapp.common.model.GroupMessageDTO;
import com.yun.chatapp.common.model.Message;
import com.yun.chatapp.websocket.netty.ChatHandlerNetty;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitHandler;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
/**
 * chat.group.q 统一承载 GroupMessageDTO（type 区分 CHAT / READ）。
 * 接收者由 group-service 查库算好随消息带过来，这里只拿 receiverIds 跟本机内存在线表配对，
 * 在线就推、不在线就不推，消费端不再查库、不再经 Feign 调用 group-service。
 */
@RabbitListener(queues = RabbitMQConfig.QUEUE_GROUP, containerFactory = "rabbitListenerContainerFactory")
public class GroupMessageConsumer {

    @RabbitHandler
    public void onGroupMessage(GroupMessageDTO dto) {
        List<Long> receiverIds = dto.getReceiverIds();
        if (GroupMessageDTO.TYPE_READ.equals(dto.getType())) {
            onGroupReadEvent(dto, receiverIds);
        } else {
            onGroupChat(dto, receiverIds);
        }
    }

    /** 群消息：构造 CHAT 信封推给在线的接收者 */
    private void onGroupChat(GroupMessageDTO dto, List<Long> receiverIds) {
        Message push = Message.builder()
                .type(ChatHandlerNetty.MSG_TYPE_CHAT)
                .chatType(ChatType.GROUP.code())
                .groupId(dto.getGroupId())
                .senderId(dto.getSenderId())
                .msgType(dto.getMsgType())
                .content(dto.getContent())
                .audio(dto.getAudio())
                .audioDuration(dto.getAudioDuration())
                .data(dto)
                .build();
        pushToOnline(receiverIds, push);
    }

    /** 群已读：构造 READ 信封推给在线的接收者，用于实时刷新最后一条消息的已读人数 */
    private void onGroupReadEvent(GroupMessageDTO dto, List<Long> receiverIds) {
        Message push = Message.builder()
                .type(ChatHandlerNetty.MSG_TYPE_READ)
                .chatType(ChatType.GROUP.code())
                .groupId(dto.getGroupId())
                .senderId(dto.getSenderId())
                .data(dto)
                .build();
        pushToOnline(receiverIds, push);
        log.info("收到群已读事件: groupId={}, fromUserId={}, lastMsgId={}",
                dto.getGroupId(), dto.getSenderId(), dto.getLastMsgId());
    }

    /**
     * 跟本机内存在线表配对推送：ChatHandlerNetty.pushToUser 内部按 userId 取 channel 并校验 isActive，
     * 在线才写、不在线直接跳过。
     */
    private void pushToOnline(List<Long> receiverIds, Message push) {
        ChatHandlerNetty.pushToUsers(receiverIds, push);
    }
}
