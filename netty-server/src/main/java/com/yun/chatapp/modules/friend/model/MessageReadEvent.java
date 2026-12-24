package com.yun.chatapp.modules.friend.model;

import java.time.LocalDateTime;

/** 私聊已读事件：单机版契约。 */
public record MessageReadEvent(
        Long fromUserId,
        Long toUserId,
        String relationKey,
        LocalDateTime readTime,
        Long lastMsgId) {}
