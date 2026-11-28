package com.yun.chatapp.modules.group.model;

import lombok.Builder;

@Builder
public record GroupMemberVO(
        Long userId,
        String nickname,
        String groupNickname,
        String avatar,
        boolean owner,
        boolean me) {
}