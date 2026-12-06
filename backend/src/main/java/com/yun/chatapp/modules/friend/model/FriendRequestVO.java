package com.yun.chatapp.modules.friend.model;

import java.time.LocalDateTime;
import lombok.Builder;

@Builder
public record FriendRequestVO(
        Long requestId,
        /** IN=我收到，OUT=我发出 */
        String direction,
        Long fromUserId,
        String fromName,
        String fromAvatar,
        Long toUserId,
        String toName,
        String toAvatar,
        String message,
        /** 0=待处理 1=已同意 2=已拒绝 */
        Integer status,
        /** 接收者是否已读：0=未读 1=已读（仅 direction=IN 时为接收者视角有效） */
        Integer toUserRead,
        LocalDateTime createTime) {
}