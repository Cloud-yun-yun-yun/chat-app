package com.yun.collab.modules.group.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.github.houbb.sensitive.word.core.SensitiveWordHelper;
import com.yun.collab.common.config.RabbitMQConfig;
import com.yun.collab.common.context.BaseContext;
import com.yun.collab.common.hadndler.BusinessException;
import com.yun.collab.modules.group.dao.GroupMemberMapper;
import com.yun.collab.modules.group.dao.GroupMessageMapper;
import com.yun.collab.modules.group.model.GroupMember;
import com.yun.collab.modules.group.model.GroupMessage;
import com.yun.collab.modules.group.model.GroupMessageDTO;
import com.yun.collab.modules.user.dao.UserMapper;
import com.yun.collab.modules.user.model.User;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class GroupMessageService extends ServiceImpl<GroupMessageMapper, GroupMessage> {

    private final GroupMemberMapper groupMemberMapper;

    private final UserMapper userMapper;

    private final RabbitTemplate rabbitTemplate;

    public List<GroupMessage> history(Long groupId) {
        Long userId = BaseContext.getCurrentId();
        checkMember(groupId, userId);

        List<GroupMessage> messages = list(new LambdaQueryWrapper<GroupMessage>()
                .eq(GroupMessage::getGroupId, groupId)
                .orderByAsc(GroupMessage::getCreateTime));
        fillSenderNames(messages);
        return messages;
    }

    /**
     * 保存一条群聊消息并回填完整记录（含 id/createTime/senderName），供 WebSocket 广播使用。
     */
    public GroupMessage saveGroupMessage(Long userId, Long groupId, String content) {
        checkMember(groupId, userId);
        if (!StringUtils.hasText(content)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "消息内容不能为空");
        }
        if (SensitiveWordHelper.contains(content)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "消息包含违规词汇");
        }

        GroupMessage message = GroupMessage.builder()
                .groupId(groupId)
                .senderId(userId)
                .senderName(lookupGroupNickname(groupId, userId))
                .content(content)
                .createTime(LocalDateTime.now())
                .build();
        save(message);
        return message;
    }

    /**
     * 发送群聊消息：写路径上完成校验与落库，把已保存的消息发布到队列，由消费者推送给群成员。
     */
    public GroupMessage sendGroupMessage(Long userId, Long groupId, String content) {
        GroupMessage saved = saveGroupMessage(userId, groupId, content);
        rabbitTemplate.convertAndSend(RabbitMQConfig.CHAT_EXCHANGE, RabbitMQConfig.ROUTING_GROUP, saved);
        return saved;
    }

    /**
     * 发送者名称优先取群昵称，未设置时回退用户昵称。
     */
    private String lookupGroupNickname(Long groupId, Long userId) {
        GroupMember member = groupMemberMapper.selectOne(new LambdaQueryWrapper<GroupMember>()
                .eq(GroupMember::getGroupId, groupId)
                .eq(GroupMember::getUserId, userId));
        if (member != null && StringUtils.hasText(member.getGroupNickname())) {
            return member.getGroupNickname();
        }
        User user = userMapper.selectById(userId);
        String nickname = user == null ? null : user.getNickname();
        return StringUtils.hasText(nickname) ? nickname : "成员";
    }

    /**
     * 查询群内所有成员 id，用于服务端判断"推送给哪些在线用户"。
     */
    public List<Long> listMemberIds(Long groupId) {
        return groupMemberMapper.selectList(new LambdaQueryWrapper<GroupMember>()
                        .eq(GroupMember::getGroupId, groupId))
                .stream()
                .map(GroupMember::getUserId)
                .toList();
    }

    /**
     * 补齐消息昵称快照：存量数据没有 sender_name 时，按 senderId 回查用户表填充。
     */
    private void fillSenderNames(List<GroupMessage> messages) {
        Set<Long> ids = messages.stream()
                .filter(m -> !StringUtils.hasText(m.getSenderName()))
                .map(GroupMessage::getSenderId)
                .collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return;
        }
        Map<Long, String> nicknameMap = userMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(User::getId, User::getNickname));
        messages.forEach(m -> {
            if (!StringUtils.hasText(m.getSenderName())) {
                m.setSenderName(nicknameMap.get(m.getSenderId()));
            }
        });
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