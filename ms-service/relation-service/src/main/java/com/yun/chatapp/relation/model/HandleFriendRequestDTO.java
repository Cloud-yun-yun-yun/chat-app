package com.yun.chatapp.relation.model;

import lombok.Builder;

@Builder
public record HandleFriendRequestDTO(Long requestId, Boolean accept) {
}