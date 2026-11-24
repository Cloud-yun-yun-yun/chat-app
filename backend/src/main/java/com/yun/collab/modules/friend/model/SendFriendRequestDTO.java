package com.yun.collab.modules.friend.model;

import lombok.Builder;

@Builder
public record SendFriendRequestDTO(String phone, String message) {
}