package com.yun.chatapp.modules.user.model;

import lombok.Builder;

@Builder
public record LogoutDTO(String token) {
}