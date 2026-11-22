package com.yun.collab.modules.group.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.github.houbb.sensitive.word.core.SensitiveWordHelper;
import com.yun.collab.common.context.BaseContext;
import com.yun.collab.common.hadndler.BusinessException;
import com.yun.collab.modules.group.dao.GroupInfoMapper;
import com.yun.collab.modules.group.dao.GroupMemberMapper;
import com.yun.collab.modules.group.dao.GroupMessageMapper;
import com.yun.collab.modules.group.model.GroupInfo;
import com.yun.collab.modules.group.model.GroupInfoDTO;
import com.yun.collab.modules.group.model.GroupInfoVO;
import com.yun.collab.modules.group.model.GroupJoinDTO;
import com.yun.collab.modules.group.model.GroupMember;
import com.yun.collab.modules.group.model.GroupMessage;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class GroupInfoService extends ServiceImpl<GroupInfoMapper, GroupInfo> {

    private final GroupMemberMapper groupMemberMapper;

    private final GroupMessageMapper groupMessageMapper;

    @Transactional
    public GroupInfoVO createGroup(GroupInfoDTO dto) {
        String groupName = dto.groupName();
        if (!StringUtils.hasText(groupName)) {
            groupName = "未命名群聊";
        }
        if (SensitiveWordHelper.contains(groupName)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "群聊名称包含违规词汇，请修改后重试");
        }

        Long ownerId = BaseContext.getCurrentId();
        String inviteCode = generateInviteCode();

        GroupInfo info = GroupInfo.builder()
                .groupName(groupName)
                .groupOwner(ownerId)
                .inviteCode(inviteCode)
                .createTime(LocalDateTime.now())
                .build();
        save(info);

        groupMemberMapper.insert(GroupMember.builder()
                .groupId(info.getId())
                .userId(ownerId)
                .joinTime(LocalDateTime.now())
                .build());

        return GroupInfoVO.builder()
                .id(info.getId())
                .groupName(groupName)
                .groupOwner(ownerId)
                .inviteCode(inviteCode)
                .createTime(info.getCreateTime())
                .build();
    }

    public List<GroupInfoVO> listMyGroups() {
        Long userId = BaseContext.getCurrentId();

        List<Long> groupIds = groupMemberMapper.selectList(new LambdaQueryWrapper<GroupMember>()
                        .eq(GroupMember::getUserId, userId))
                .stream()
                .map(GroupMember::getGroupId)
                .toList();
        if (groupIds.isEmpty()) {
            return List.of();
        }

        List<GroupInfo> groups = list(new LambdaQueryWrapper<GroupInfo>()
                .in(GroupInfo::getId, groupIds));

        Map<Long, GroupMessage> latestByGroup = groupMessageMapper.selectList(new LambdaQueryWrapper<GroupMessage>()
                        .in(GroupMessage::getGroupId, groupIds)
                        .orderByDesc(GroupMessage::getCreateTime))
                .stream()
                .collect(Collectors.toMap(GroupMessage::getGroupId, m -> m, (m1, m2) -> m1));

        return groups.stream()
                .map(group -> {
                    GroupMessage latest = latestByGroup.get(group.getId());
                    return GroupInfoVO.builder()
                            .id(group.getId())
                            .groupName(group.getGroupName())
                            .groupOwner(group.getGroupOwner())
                            .inviteCode(group.getInviteCode())
                            .createTime(group.getCreateTime())
                            .lastMessage(latest == null ? null : latest.getContent())
                            .lastMessageTime(latest == null ? null : latest.getCreateTime())
                            .build();
                })
                .sorted(Comparator.comparing(GroupInfoVO::lastMessageTime,
                        Comparator.nullsFirst(Comparator.reverseOrder())))
                .toList();
    }

    @Transactional
    public String joinGroup(String inviteCode) {
        if (!StringUtils.hasText(inviteCode)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "邀请码不能为空");
        }
        GroupInfo group = getOne(new LambdaQueryWrapper<GroupInfo>()
                .eq(GroupInfo::getInviteCode, inviteCode));
        if (group == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "邀请码无效");
        }

        Long userId = BaseContext.getCurrentId();
        Long count = groupMemberMapper.selectCount(new LambdaQueryWrapper<GroupMember>()
                .eq(GroupMember::getGroupId, group.getId())
                .eq(GroupMember::getUserId, userId));
        if (count > 0) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "您已在群聊中");
        }

        groupMemberMapper.insert(GroupMember.builder()
                .groupId(group.getId())
                .userId(userId)
                .joinTime(LocalDateTime.now())
                .build());
        return "加入成功";
    }

    @Transactional
    public String quitGroup(Long groupId) {
        GroupInfo group = getById(groupId);
        if (group == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "群聊不存在");
        }

        Long userId = BaseContext.getCurrentId();
        boolean isOwner = userId.equals(group.getGroupOwner());
        if (isOwner) {
            dissolveGroup(groupId);
            return "群主已退出，群聊已解散";
        }

        int removed = groupMemberMapper.delete(new LambdaQueryWrapper<GroupMember>()
                .eq(GroupMember::getGroupId, groupId)
                .eq(GroupMember::getUserId, userId));
        if (removed == 0) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "您不在该群聊中");
        }
        return "退出群聊成功";
    }

    @Transactional
    public String deleteGroup(Long groupId) {
        GroupInfo group = getById(groupId);
        if (group == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "群聊不存在");
        }

        Long userId = BaseContext.getCurrentId();
        if (!userId.equals(group.getGroupOwner())) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "只有群主可以解散群聊");
        }

        dissolveGroup(groupId);
        return "群聊已解散";
    }

    private void dissolveGroup(Long groupId) {
        removeById(groupId);
        groupMemberMapper.delete(new LambdaQueryWrapper<GroupMember>()
                .eq(GroupMember::getGroupId, groupId));
        groupMessageMapper.delete(new LambdaQueryWrapper<GroupMessage>()
                .eq(GroupMessage::getGroupId, groupId));
    }

    private String generateInviteCode() {
        String code;
        do {
            code = String.format("%08d", ThreadLocalRandom.current().nextInt(100000000));
        } while (count(new LambdaQueryWrapper<GroupInfo>()
                .eq(GroupInfo::getInviteCode, code)) > 0);
        return code;
    }
}