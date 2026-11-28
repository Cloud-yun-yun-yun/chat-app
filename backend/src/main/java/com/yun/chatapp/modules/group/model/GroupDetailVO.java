package com.yun.chatapp.modules.group.model;

import java.time.LocalDateTime;
import java.util.List;
import lombok.Builder;

@Builder
public record GroupDetailVO(
        Long id,
        String groupName,
        Long groupOwner,
        String inviteCode,
        LocalDateTime createTime,
        Long myUserId,
        String myNickname,
        String myGroupNickname,
        List<GroupMemberVO> members) {
}