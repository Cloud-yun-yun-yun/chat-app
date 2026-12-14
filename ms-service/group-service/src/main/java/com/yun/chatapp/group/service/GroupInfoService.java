package com.yun.chatapp.group.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.github.houbb.sensitive.word.core.SensitiveWordHelper;
import com.yun.chatapp.common.context.BaseContext;
import com.yun.chatapp.common.hadndler.BusinessException;
import com.yun.chatapp.common.model.GroupMessage;
import com.yun.chatapp.common.model.Result;
import com.yun.chatapp.group.dao.GroupInfoMapper;
import com.yun.chatapp.group.dao.GroupMemberMapper;
import com.yun.chatapp.group.dao.GroupMessageMapper;
import com.yun.chatapp.group.feign.UserServiceClient;
import com.yun.chatapp.group.model.GroupDetailVO;
import com.yun.chatapp.group.model.GroupInfo;
import com.yun.chatapp.group.model.GroupInfoDTO;
import com.yun.chatapp.group.model.GroupInfoVO;
import com.yun.chatapp.group.model.GroupMember;
import com.yun.chatapp.group.model.GroupMemberVO;
import com.yun.chatapp.group.model.UpdateGroupNicknameDTO;
import com.yun.chatapp.group.model.UserBriefVO;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

@Slf4j
@Service
@RequiredArgsConstructor
public class GroupInfoService extends ServiceImpl<GroupInfoMapper, GroupInfo> {

    private final GroupMemberMapper groupMemberMapper;

    private final GroupMessageMapper groupMessageMapper;

    private final UserServiceClient userServiceClient;

    private final GroupMessageService groupMessageService;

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

        // 群主入群：默认群昵称取用户昵称，后续可自行修改
        List<Long> ownerIds = List.of(ownerId);
        Result<Map<Long, UserBriefVO>> briefResult = userServiceClient.listBriefByUserIds(ownerIds);
        Map<Long, UserBriefVO> briefMap = briefResult == null || briefResult.getData() == null
                ? Map.of() : briefResult.getData();
        UserBriefVO meBrief = briefMap.get(ownerId);
        groupMemberMapper.insert(GroupMember.builder()
                .groupId(info.getId())
                .userId(ownerId)
                .groupNickname(meBrief == null ? null : meBrief.nickname())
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

        // 群聊未读数：未读 = 群最大序列号 - 我方已读序列号（纯 Redis 计算，chat:seq:group 自增键 与 chat:read:group 哈希做差）
        Map<Long, Long> unreadByGroup = groupMessageService.listUnreadCounts(userId, groupIds);

        return groups.stream()
                .map(group -> {
                    GroupMessage latest = latestByGroup.get(group.getId());
                    return GroupInfoVO.builder()
                            .id(group.getId())
                            .groupName(group.getGroupName())
                            .groupOwner(group.getGroupOwner())
                            .inviteCode(group.getInviteCode())
                            .createTime(group.getCreateTime())
                            .lastMessage(latest == null ? null : previewText(latest))
                            .lastMessageType(latest == null ? null : latest.getMsgType())
                            .lastMessageTime(latest == null ? null : latest.getCreateTime())
                            .unreadCount(unreadByGroup.getOrDefault(group.getId(), 0L))
                            .build();
                })
                .sorted(Comparator.comparing(GroupInfoVO::lastMessageTime,
                        Comparator.nullsFirst(Comparator.reverseOrder())))
                .toList();
    }

    /** 会话最后一条消息的预览文案：新数据落库时 content 已是占位文本；存量媒体消息 content 可能为空，按消息类型兜底，避免前端误判为语音。 */
    private String previewText(GroupMessage latest) {
        String content = latest.getContent();
        if (StringUtils.hasText(content)) {
            return content;
        }
        String type = latest.getMsgType();
        if (GroupMessage.MSG_TYPE_AUDIO.equals(type)) {
            return "[语音消息]";
        }
        if (GroupMessage.MSG_TYPE_IMAGE.equals(type)) {
            return "[图片]";
        }
        if (GroupMessage.MSG_TYPE_FILE.equals(type)) {
            return "[文件]";
        }
        return content;
    }

    /**
     * 群聊详情：群信息 + 成员列表（昵称/头像/是否群主/是否我）+ 我的昵称
     */
    public GroupDetailVO groupDetail(Long groupId) {
        Long userId = BaseContext.getCurrentId();
        GroupInfo group = getById(groupId);
        if (group == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "群聊不存在");
        }

        Long memberCount = groupMemberMapper.selectCount(new LambdaQueryWrapper<GroupMember>()
                .eq(GroupMember::getGroupId, groupId)
                .eq(GroupMember::getUserId, userId));
        if (memberCount == 0) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "您不是该群聊成员");
        }

        List<GroupMember> members = groupMemberMapper.selectList(new LambdaQueryWrapper<GroupMember>()
                .eq(GroupMember::getGroupId, groupId));
        if (members.isEmpty()) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "群聊成员为空");
        }

        List<Long> userIds = members.stream()
                .map(GroupMember::getUserId)
                .toList();
        Result<Map<Long, UserBriefVO>> briefResult = userServiceClient.listBriefByUserIds(userIds);
        Map<Long, UserBriefVO> briefMap = briefResult == null || briefResult.getData() == null
                ? Map.of() : briefResult.getData();

        List<GroupMemberVO> memberVOs = members.stream()
                .filter(m -> briefMap.get(m.getUserId()) != null)
                .map(m -> GroupMemberVO.builder()
                        .userId(m.getUserId())
                        .nickname(briefMap.get(m.getUserId()).nickname())
                        .groupNickname(StringUtils.hasText(m.getGroupNickname())
                                ? m.getGroupNickname()
                                : briefMap.get(m.getUserId()).nickname())
                        .avatar(briefMap.get(m.getUserId()).avatar())
                        .owner(m.getUserId().equals(group.getGroupOwner()))
                        .me(m.getUserId().equals(userId))
                        .build())
                .toList();

        UserBriefVO me = briefMap.get(userId);
        GroupMember myMember = members.stream()
                .filter(m -> m.getUserId().equals(userId))
                .findFirst()
                .orElse(null);
        String myGroupNickname = myMember != null && StringUtils.hasText(myMember.getGroupNickname())
                ? myMember.getGroupNickname()
                : (me == null ? null : me.nickname());
        return GroupDetailVO.builder()
                .id(group.getId())
                .groupName(group.getGroupName())
                .groupOwner(group.getGroupOwner())
                .inviteCode(group.getInviteCode())
                .createTime(group.getCreateTime())
                .myUserId(userId)
                .myNickname(me == null ? null : me.nickname())
                .myGroupNickname(myGroupNickname)
                .members(memberVOs)
                .build();
    }

    /**
     * 修改我的群昵称：仅群内成员可修改自己的群昵称
     */
    @Transactional
    public String updateGroupNickname(UpdateGroupNicknameDTO dto) {
        if (dto == null || dto.groupId() == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "缺少群聊标识");
        }
        String nickname = dto.groupNickname();
        if (!StringUtils.hasText(nickname)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "群昵称不能为空");
        }
        if (nickname.length() > 50) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "群昵称最长 50 个字符");
        }
        if (SensitiveWordHelper.contains(nickname)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "群昵称包含违规词汇，请修改后重试");
        }

        Long userId = BaseContext.getCurrentId();
        GroupMember member = groupMemberMapper.selectOne(new LambdaQueryWrapper<GroupMember>()
                .eq(GroupMember::getGroupId, dto.groupId())
                .eq(GroupMember::getUserId, userId));
        if (member == null) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "您不是该群聊成员");
        }

        GroupMember update = new GroupMember();
        update.setId(member.getId());
        update.setGroupNickname(nickname);
        groupMemberMapper.updateById(update);
        return "群昵称修改成功";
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

        // 入群：默认群昵称取用户昵称，后续可自行修改
        List<Long> ownerIds = List.of(userId);
        Result<Map<Long, UserBriefVO>> briefResult = userServiceClient.listBriefByUserIds(ownerIds);
        Map<Long, UserBriefVO> briefMap = briefResult == null || briefResult.getData() == null
                ? Map.of() : briefResult.getData();
        UserBriefVO meBrief = briefMap.get(userId);
        String groupNickname = meBrief == null ? null : meBrief.nickname();
        groupMemberMapper.insert(GroupMember.builder()
                .groupId(group.getId())
                .userId(userId)
                .groupNickname(groupNickname)
                .joinTime(LocalDateTime.now())
                .build());

        // 入群问候：作为一条普通群消息发到 MQ，走与用户发送消息完全相同的链路（落库→查接收者→队列→WSS 推送）。
        // 用事务同步在提交后再发，确保消费端按 receiverIds 推送时，新成员关系已经对查库可见。
        final Long joinedGroupId = group.getId();
        final String helloNickname = StringUtils.hasText(groupNickname) ? groupNickname : "新成员";
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    sendJoinHelloMessage(joinedGroupId, userId, helloNickname);
                }
            });
        } else {
            sendJoinHelloMessage(joinedGroupId, userId, helloNickname);
        }
        return "加入成功";
    }

    /**
     * 新成员入群问候：发送一条"大家好，我是xx"的普通群文本消息。
     * 完全复用 sendGroupMessage 的链路（校验→落库→查接收者→发 MQ→WSS 实时推送），
     * 发送者即新成员本人，因此业务层算接收者时会排除自己，群内其他在线成员可实时看到。
     * 问候消息失败不应影响入群主流程，故此处吞掉异常仅记录日志。
     */
    private void sendJoinHelloMessage(Long groupId, Long userId, String nickname) {
        try {
            groupMessageService.sendGroupMessage(userId, groupId, GroupMessage.MSG_TYPE_TEXT,
                    "大家好，我是" + nickname, null, null, null, null, null, null);
        } catch (Exception e) {
            log.warn("新成员入群问候消息发送失败, groupId={}, userId={}", groupId, userId, e);
        }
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