package com.yun.chatapp.modules.user.model;

import lombok.Builder;

@Builder
public record UpdateUserDTO(String avatar, String nickname, String phone) {
}