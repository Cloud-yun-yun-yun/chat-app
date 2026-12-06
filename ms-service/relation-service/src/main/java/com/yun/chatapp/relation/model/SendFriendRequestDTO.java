package com.yun.chatapp.relation.model;

import lombok.Builder;

@Builder
public record SendFriendRequestDTO(String phone, String message) {
}