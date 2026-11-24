package com.yun.collab.modules.friend.model;

import lombok.Builder;

@Builder
public record FriendVO(
        Long friendId,
        String nickname,
        String avatar,
        String lastMessage,
        java.time.LocalDateTime lastMessageTime) {
}