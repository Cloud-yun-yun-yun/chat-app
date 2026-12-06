package com.yun.chatapp.group.model;

import lombok.Builder;

@Builder
public record UpdateGroupNicknameDTO(Long groupId, String groupNickname) {
}