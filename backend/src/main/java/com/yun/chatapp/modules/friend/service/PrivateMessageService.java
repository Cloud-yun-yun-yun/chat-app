package com.yun.chatapp.modules.friend.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.github.houbb.sensitive.word.core.SensitiveWordHelper;
import com.yun.chatapp.common.config.RabbitMQConfig;
import com.yun.chatapp.common.context.BaseContext;
import com.yun.chatapp.common.hadndler.BusinessException;
import com.yun.chatapp.modules.friend.dao.FriendMapper;
import com.yun.chatapp.modules.friend.dao.PrivateMessageMapper;
import com.yun.chatapp.modules.friend.model.Friend;
import com.yun.chatapp.modules.friend.model.PrivateMessage;
import com.yun.chatapp.modules.user.dao.UserMapper;
import com.yun.chatapp.modules.user.model.User;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class PrivateMessageService extends ServiceImpl<PrivateMessageMapper, PrivateMessage> {

    private final UserMapper userMapper;

    private final FriendMapper friendMapper;

    private final RabbitTemplate rabbitTemplate;

    /**
     * 私聊历史消息：仅好友之间可查看，按时间正序返回
     */
    public List<PrivateMessage> history(Long friendId) {
        Long userId = BaseContext.getCurrentId();
        if (friendId == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "缺少聊天对象");
        }
        if (!isFriend(userId, friendId)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "你们还不是好友，无法查看聊天记录");
        }
        return list(new LambdaQueryWrapper<PrivateMessage>()
                .and(w -> w.eq(PrivateMessage::getFromUserId, userId)
                        .eq(PrivateMessage::getToUserId, friendId)
                        .or()
                        .eq(PrivateMessage::getFromUserId, friendId)
                        .eq(PrivateMessage::getToUserId, userId))
                .orderByAsc(PrivateMessage::getCreateTime));
    }

    private boolean isFriend(Long userId, Long friendId) {
        Long count = friendMapper.selectCount(new LambdaQueryWrapper<Friend>()
                .eq(Friend::getUserId, userId)
                .eq(Friend::getFriendId, friendId));
        return count != null && count > 0;
    }

    public void validatePrivateMessage(Long fromUserId, Long toUserId, String content) {
        if (toUserId == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "缺少目标用户");
        }
        if (toUserId.equals(fromUserId)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "不能给自己发送消息");
        }
        if (!StringUtils.hasText(content)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "消息内容不能为空");
        }
        if (SensitiveWordHelper.contains(content)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "消息包含违规词汇");
        }
    }

    public PrivateMessage savePrivateMessage(Long fromUserId, Long toUserId, String content) {
        validatePrivateMessage(fromUserId, toUserId, content);

        PrivateMessage message = PrivateMessage.builder()
                .fromUserId(fromUserId)
                .fromName(lookupNickname(fromUserId))
                .toUserId(toUserId)
                .content(content)
                .createTime(LocalDateTime.now())
                .build();
        save(message);
        return message;
    }

    /**
     * 发送私聊：写路径上完成校验与落库，把已保存的消息发布到队列，由消费者负责推送。
     */
    public PrivateMessage sendPrivateMessage(Long fromUserId, Long toUserId, String content) {
        PrivateMessage saved = savePrivateMessage(fromUserId, toUserId, content);
        rabbitTemplate.convertAndSend(RabbitMQConfig.CHAT_EXCHANGE, RabbitMQConfig.ROUTING_USER, saved);
        return saved;
    }

    private String lookupNickname(Long userId) {
        User user = userMapper.selectById(userId);
        String nickname = user == null ? null : user.getNickname();
        return StringUtils.hasText(nickname) ? nickname : "成员";
    }
}