package com.yun.collab.modules.WebSocketChat.model;

import lombok.Builder;

@Builder
public record WsMessage(
        String type,
        String chatType,
        Long groupId,
        Long toUserId,
        String content,
        Object data) {}