package com.yun.chatapp.common.model;

import lombok.Builder;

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
        String image,
        String fileName,
        String file,
        Long fileSize,
        Object data) {}