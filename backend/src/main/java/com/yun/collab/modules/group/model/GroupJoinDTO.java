package com.yun.collab.modules.group.model;


import lombok.Builder;

@Builder
public record GroupJoinDTO(String inviteCode) {
}