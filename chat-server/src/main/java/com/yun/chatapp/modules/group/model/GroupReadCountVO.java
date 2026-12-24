package com.yun.chatapp.modules.group.model;

import lombok.Builder;

/**
 * 群消息已读人数查询结果：messageId 供前端按 id 覆盖对应消息的已读人数。
 */
@Builder
public record GroupReadCountVO(
        Long messageId,
        Long readCount) {}