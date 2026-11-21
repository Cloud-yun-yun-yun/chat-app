package com.yun.collab.modules.group.model;

import lombok.Builder;

@Builder
public record GroupInfoVO(String groupName, Long groupOwner, String inviteCode) {
}