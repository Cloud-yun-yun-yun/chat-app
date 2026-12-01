package com.yun.chatapp.modules.group.model;

import java.time.LocalDateTime;

/**
 * 群聊已读事件：某群成员标记群消息已读后发送，走 chat.group 队列。
 * 消费端将已读事件通过 WSS 推送给群里其他成员，用于实时刷新"最后一条消息多少人已读"。
 */
public record GroupReadEvent(
        Long groupId,
        Long fromUserId,
        LocalDateTime readTime,
        Long lastMsgId) {}