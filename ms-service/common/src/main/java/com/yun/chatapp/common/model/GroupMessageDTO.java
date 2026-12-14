package com.yun.chatapp.common.model;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 群聊消息队列统一传输体：chat.group.q 中的群消息(CHAT)与群已读(READ)都用它承载。
 * 字段与 GroupMessage 基本一致，额外带 receiverIds——业务层(group-service)查库算出的接收者集合
 * （已排除发送者本人），消费端(websocket-service)只拿它与本机内存在线表配对，有就推、没有不推，
 * 无需再经 Feign 反查群成员。与单机版 GroupMessageDTO 同构，只是包名收拢到公共模块。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GroupMessageDTO implements Serializable {

    /** 载荷类型：群消息 */
    public static final String TYPE_CHAT = "CHAT";
    /** 载荷类型：群已读事件 */
    public static final String TYPE_READ = "READ";

    /** 载荷类型，供单一 @RabbitHandler 区分消息与已读 */
    private String type;

    /** 接收者 id 集合（业务层查库得出，已排除发送者/已读者本人） */
    private List<Long> receiverIds;

    // === 群消息字段（与 GroupMessage 一致，前端 push.data 依赖这些字段） ===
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

    // === 群已读事件字段 ===
    /** 已读游标对应的最后一条消息 id */
    private Long lastMsgId;
    /** 已读时间 */
    private LocalDateTime readTime;
}