package com.yun.collab.modules.group.model;


import lombok.Builder;

@Builder
public record GroupMessageDTO(Long groupId, String content) {
}