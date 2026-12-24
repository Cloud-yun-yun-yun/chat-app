package com.yun.chatapp.websocket.rabbit;

import com.yun.chatapp.common.config.RabbitMQConfig;
import com.yun.chatapp.common.model.ChatType;
import com.yun.chatapp.common.model.Message;
import com.yun.chatapp.websocket.netty.ChatHandlerNetty;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitHandler;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * 群聊消息消费端：订阅 chat.group.q。
 * 接收者由业务层查库算好随消息带来，这里只拿 receiverIds 跟本机在线表配对，在线才推。
 * 兼容单机版（modules.group.model）与微服务版（common.model）两套 GroupMessageDTO 契约。
 */
@Slf4j
@Component
@RabbitListener(queues = RabbitMQConfig.QUEUE_GROUP, containerFactory = "rabbitListenerContainerFactory")
public class GroupMessageConsumer {

    /** 微服务版群消息 */
    @RabbitHandler
    public void onGroupMessageMs(com.yun.chatapp.common.model.GroupMessageDTO dto) {
        dispatch(dto.getType(), dto.getReceiverIds(), dto.getGroupId(), dto.getSenderId(),
                dto.getMsgType(), dto.getContent(), dto.getAudio(), dto.getAudioDuration(),
                dto.getLastMsgId(), dto);
    }

    /** 单机版群消息 */
    @RabbitHandler
    public void onGroupMessageLocal(com.yun.chatapp.modules.group.model.GroupMessageDTO dto) {
        dispatch(dto.getType(), dto.getReceiverIds(), dto.getGroupId(), dto.getSenderId(),
                dto.getMsgType(), dto.getContent(), dto.getAudio(), dto.getAudioDuration(),
                dto.getLastMsgId(), dto);
    }

    private void dispatch(String type, List<Long> receiverIds, Long groupId, Long senderId,
                          String msgType, String content, String audio, Integer audioDuration,
                          Long lastMsgId, Object payload) {
        boolean isRead = "READ".equals(type);
        Message push = Message.builder()
                .type(isRead ? ChatHandlerNetty.MSG_TYPE_READ : ChatHandlerNetty.MSG_TYPE_CHAT)
                .chatType(ChatType.GROUP.code())
                .groupId(groupId)
                .senderId(senderId)
                .msgType(msgType)
                .content(content)
                .audio(audio)
                .audioDuration(audioDuration)
                .data(payload)
                .build();
        // 跟本机内在线表配对：在线才写、不在线跳过
        ChatHandlerNetty.pushToUsers(receiverIds, push);
        if (isRead) {
            log.info("收到群已读事件: groupId={}, fromUserId={}, lastMsgId={}", groupId, senderId, lastMsgId);
        }
    }
}
