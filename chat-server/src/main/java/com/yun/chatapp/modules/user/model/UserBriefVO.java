package com.yun.chatapp.modules.user.model;

import lombok.Builder;

@Builder
public record UserBriefVO(
        Long id,
        String nickname,
        String avatar) {
}