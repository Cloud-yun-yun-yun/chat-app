package com.yun.chatapp.common.model;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 私聊已读事件：跨服务消息契约，接收方标记某会话已读后走 chat.user 队列。
 * 字段与单机版 com.yun.chatapp.modules.friend.model.MessageReadEvent 完全一致，
 * 生产端与消费端共用同一类型。
 */
public record MessageReadEvent(
        Long fromUserId,
        Long toUserId,
        String relationKey,
        LocalDateTime readTime,
        Long lastMsgId) implements Serializable {}