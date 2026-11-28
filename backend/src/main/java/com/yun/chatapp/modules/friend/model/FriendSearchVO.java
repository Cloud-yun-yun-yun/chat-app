package com.yun.chatapp.modules.friend.model;

import lombok.Builder;

@Builder
public record FriendSearchVO(
        Long userId,
        String nickname,
        String avatar,
        boolean isSelf,
        boolean isFriend,
        boolean requestSent) {
}