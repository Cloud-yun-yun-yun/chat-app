package com.yun.chatapp.common.model;

import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 私聊消息：微服务版契约（relation-service 发布）。
 * 字段与线上完全一致；去掉 MyBatis 注解（本服务只读 MQ、不落库）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PrivateMessage implements Serializable {

    public static final String MSG_TYPE_TEXT = "TEXT";
    public static final String MSG_TYPE_AUDIO = "AUDIO";
    public static final String MSG_TYPE_IMAGE = "IMAGE";
    public static final String MSG_TYPE_FILE = "FILE";

    private Long id;
    private Long fromUserId;
    private String fromName;
    private Long toUserId;
    private String content;
    @Builder.Default
    private String msgType = MSG_TYPE_TEXT;
    private String audio;
    private Integer audioDuration;
    private String image;
    private String fileName;
    private String file;
    private Long fileSize;
    private String status;
    private String relationKey;
    private Long seqNo;
    private LocalDateTime createTime;
}