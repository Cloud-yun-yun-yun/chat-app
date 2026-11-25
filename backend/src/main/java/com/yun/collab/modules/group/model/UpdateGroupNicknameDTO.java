package com.yun.collab.modules.group.model;

import lombok.Builder;

@Builder
public record UpdateGroupNicknameDTO(Long groupId, String groupNickname) {
}