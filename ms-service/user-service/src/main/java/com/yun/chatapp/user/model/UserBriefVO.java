package com.yun.chatapp.user.model;

import java.io.Serializable;
import lombok.Builder;

@Builder
public record UserBriefVO(
        Long id,
        String nickname,
        String avatar) implements Serializable {
}