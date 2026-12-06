package com.yun.chatapp.common.model;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 群聊已读事件：跨服务消息契约，群成员标记已读后走 chat.group 队列，
 * 消费端推送已读回执给群里其他成员，用于实时刷新最后一条消息的已读人数。
 * 字段与单机版 com.yun.chatapp.modules.group.model.GroupReadEvent 完全一致。
 */
public record GroupReadEvent(
        Long groupId,
        Long fromUserId,
        LocalDateTime readTime,
        Long lastMsgId) implements Serializable {}