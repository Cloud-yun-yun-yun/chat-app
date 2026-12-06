package com.yun.chatapp.common.model;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 好友申请通知：跨服务消息契约，relation-service 落库申请后走 chat.notice 队列，
 * websocket-service 消费后推送实时提醒给接收方。
 * 只携带通知所需的最小字段，避免把 relation-service 的实体暴露给消费端。
 */
public record FriendRequestNotice(
        Long requestId,
        Long fromUserId,
        String fromName,
        Long toUserId,
        String message,
        Integer status,
        LocalDateTime createTime) implements Serializable {}