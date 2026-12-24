package com.yun.chatapp.modules.group.model;

import java.time.LocalDateTime;
import lombok.Builder;

@Builder
public record GroupInfoVO(
        Long id,
        String groupName,
        Long groupOwner,
        String inviteCode,
        LocalDateTime createTime,
        String lastMessage,
        String lastMessageType,
        LocalDateTime lastMessageTime,
        Long unreadCount) {
}