package com.yun.collab.modules.user.model;

import lombok.Builder;

@Builder
public record UpdateUserDTO(String avatar, String nickname, String password) {
}