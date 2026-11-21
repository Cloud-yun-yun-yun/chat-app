package com.yun.collab.modules.user.model;

import lombok.Builder;

@Builder
public record LogoutDTO(String token) {
}