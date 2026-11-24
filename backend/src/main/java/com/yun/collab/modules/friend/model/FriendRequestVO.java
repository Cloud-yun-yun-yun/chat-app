package com.yun.collab.modules.friend.model;

import java.time.LocalDateTime;
import lombok.Builder;

@Builder
public record FriendRequestVO(
        Long requestId,
        Long fromUserId,
        String fromName,
        String fromAvatar,
        String message,
        Integer status,
        LocalDateTime createTime) {
}