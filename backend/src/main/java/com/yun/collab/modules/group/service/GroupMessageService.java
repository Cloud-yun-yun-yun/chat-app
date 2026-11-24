package com.yun.collab.modules.group.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.yun.collab.common.context.BaseContext;
import com.yun.collab.common.hadndler.BusinessException;
import com.yun.collab.modules.group.dao.GroupMemberMapper;
import com.yun.collab.modules.group.dao.GroupMessageMapper;
import com.yun.collab.modules.group.model.GroupMember;
import com.yun.collab.modules.group.model.GroupMessage;
import com.yun.collab.modules.group.model.GroupMessageDTO;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class GroupMessageService extends ServiceImpl<GroupMessageMapper, GroupMessage> {

    private final GroupMemberMapper groupMemberMapper;

    public List<GroupMessage> history(Long groupId) {
        Long userId = BaseContext.getCurrentId();
        checkMember(groupId, userId);

        return list(new LambdaQueryWrapper<GroupMessage>()
                .eq(GroupMessage::getGroupId, groupId)
                .orderByAsc(GroupMessage::getCreateTime));
    }

    private void checkMember(Long groupId, Long userId) {
        Long count = groupMemberMapper.selectCount(new LambdaQueryWrapper<GroupMember>()
                .eq(GroupMember::getGroupId, groupId)
                .eq(GroupMember::getUserId, userId));
        if (count == 0) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "您不是该群聊成员");
        }
    }
}