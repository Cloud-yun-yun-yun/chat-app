package com.yun.chatapp.common.model;

import java.io.Serializable;
import java.time.LocalDateTime;

/** 私聊已读事件：微服务版契约。 */
public record MessageReadEvent(
        Long fromUserId,
        Long toUserId,
        String relationKey,
        LocalDateTime readTime,
        Long lastMsgId) implements Serializable {}
