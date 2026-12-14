package com.yun.chatapp.modules.friend.model;

import lombok.Builder;

@Builder
public record FriendVO(
        Long friendId,
        String nickname,
        String avatar,
        String lastMessage,
        String lastMessageType,
        java.time.LocalDateTime lastMessageTime,
        Long lastMessageId,
        String lastMessageStatus,
        Long unreadCount) {
}