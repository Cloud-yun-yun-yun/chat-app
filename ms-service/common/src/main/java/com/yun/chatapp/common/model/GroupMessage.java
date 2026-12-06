package com.yun.chatapp.common.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 群聊消息：跨服务消息契约，同时是群服务落库的数据库实体。
 * 字段与单机版 com.yun.chatapp.modules.group.model.GroupMessage 完全一致，
 * 生产端（group-service）与消费端（websocket-service）共用同一类型，无需类型映射。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("group_message")
public class GroupMessage implements Serializable {

    /** 消息类型：文本 */
    public static final String MSG_TYPE_TEXT = "TEXT";

    /** 消息类型：语音 */
    public static final String MSG_TYPE_AUDIO = "AUDIO";

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long groupId;

    private Long senderId;

    private String senderName;

    private String content;

    /** 消息类型：TEXT=文本 AUDIO=语音，默认文本 */
    @Builder.Default
    private String msgType = MSG_TYPE_TEXT;

    /** 语音文件 key：消息类型为 AUDIO 时必填，如 audio/xxx.m4a */
    private String audio;

    /** 语音时长（秒）：消息类型为 AUDIO 时使用，用于播放气泡展示 */
    private Integer audioDuration;

    /** 群内消息序列号：同一群组下递增排序，群内所有消息的有效排序 id */
    private Long seqNo;

    /** 已读成员数量：该消息被群内多少成员阅读，默认 0（含发送方时由读取方负责计入） */
    private Long readCount;

    private LocalDateTime createTime;
}