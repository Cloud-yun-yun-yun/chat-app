package com.yun.collab.modules.friend.service;

import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.github.houbb.sensitive.word.core.SensitiveWordHelper;
import com.yun.collab.common.hadndler.BusinessException;
import com.yun.collab.modules.friend.dao.PrivateMessageMapper;
import com.yun.collab.modules.friend.model.PrivateMessage;
import com.yun.collab.modules.user.dao.UserMapper;
import com.yun.collab.modules.user.model.User;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class PrivateMessageService extends ServiceImpl<PrivateMessageMapper, PrivateMessage> {

    private final UserMapper userMapper;

    public PrivateMessage savePrivateMessage(Long fromUserId, Long toUserId, String content) {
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

    private String lookupNickname(Long userId) {
        User user = userMapper.selectById(userId);
        String nickname = user == null ? null : user.getNickname();
        return StringUtils.hasText(nickname) ? nickname : "成员";
    }
}