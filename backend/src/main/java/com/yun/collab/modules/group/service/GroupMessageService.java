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
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class GroupMessageService extends ServiceImpl<GroupMessageMapper, GroupMessage> {

    private final SimpMessagingTemplate messagingTemplate;

    private final GroupMemberMapper groupMemberMapper;

    public GroupMessage sendMessage(Long senderId, GroupMessageDTO dto) {
        if (dto == null || dto.groupId() == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "groupId 不能为空");
        }
        if (!StringUtils.hasText(dto.content())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "消息内容不能为空");
        }

        checkMember(dto.groupId(), senderId);

        GroupMessage message = GroupMessage.builder()
                .groupId(dto.groupId())
                .senderId(senderId)
                .content(dto.content())
                .createTime(LocalDateTime.now())
                .build();
        save(message);

        messagingTemplate.convertAndSend("/topic/group/" + dto.groupId(), message);
        return message;
    }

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