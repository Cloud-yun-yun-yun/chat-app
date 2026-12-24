package com.yun.chatapp.modules.friend.model;

import lombok.Builder;

@Builder
public record HandleFriendRequestDTO(Long requestId, Boolean accept) {
}