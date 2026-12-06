package com.yun.chatapp.group.model;


import lombok.Builder;

@Builder
public record GroupMessageDTO(Long groupId, String content) {
}