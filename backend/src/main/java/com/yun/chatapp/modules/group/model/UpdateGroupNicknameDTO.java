package com.yun.chatapp.modules.group.model;

import lombok.Builder;

@Builder
public record UpdateGroupNicknameDTO(Long groupId, String groupNickname) {
}