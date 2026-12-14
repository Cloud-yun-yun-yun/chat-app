package com.yun.chatapp.relation.model;

import java.time.LocalDateTime;
import lombok.Builder;

@Builder
public record FriendVO(
        Long friendId,
        String nickname,
        String avatar,
        String lastMessage,
        String lastMessageType,
        LocalDateTime lastMessageTime,
        Long lastMessageId,
        String lastMessageStatus,
        Long unreadCount) {
}