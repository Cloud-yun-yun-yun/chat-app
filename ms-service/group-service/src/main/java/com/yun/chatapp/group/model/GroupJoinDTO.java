package com.yun.chatapp.group.model;


import lombok.Builder;

@Builder
public record GroupJoinDTO(String inviteCode) {
}