package com.yun.chatapp.common.model;

import lombok.Builder;

/** WebSocket 出站信封：两版同构，共用一份。 */
@Builder
public record Message(
        String type,
        String chatType,
        Long senderId,
        Long groupId,
        Long toUserId,
        String msgType,
        String content,
        String audio,
        Integer audioDuration,
        Object data) {}
