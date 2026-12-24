package com.yun.chatapp.modules.group.model;

import java.time.LocalDateTime;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 群聊 MQ 传输体：单机版契约（backend 发布，type 区分 CHAT / READ）。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GroupMessageDTO {

    public static final String TYPE_CHAT = "CHAT";
    public static final String TYPE_READ = "READ";

    private String type;
    private List<Long> receiverIds;

    private Long id;
    private Long groupId;
    private Long senderId;
    private String senderName;
    private String content;
    private String msgType;
    private String audio;
    private Integer audioDuration;
    private String image;
    private String fileName;
    private String file;
    private Long fileSize;
    private Long seqNo;
    private Long readCount;
    private LocalDateTime createTime;

    private Long lastMsgId;
    private LocalDateTime readTime;
}