package com.yun.chatapp.modules.group.model;


import lombok.Builder;

@Builder
public record GroupMessageDTO(Long groupId, String content) {
}