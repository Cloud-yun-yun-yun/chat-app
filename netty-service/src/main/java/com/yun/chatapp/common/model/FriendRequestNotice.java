package com.yun.chatapp.common.model;

import java.io.Serializable;
import java.time.LocalDateTime;

/** 好友申请通知：微服务版契约（relation-service 发布）。 */
public record FriendRequestNotice(
        Long requestId,
        Long fromUserId,
        String fromName,
        Long toUserId,
        String message,
        Integer status,
        LocalDateTime createTime) implements Serializable {}
