package com.yun.chatapp.relation.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.github.houbb.sensitive.word.core.SensitiveWordHelper;
import com.yun.chatapp.common.context.BaseContext;
import com.yun.chatapp.common.hadndler.BusinessException;
import com.yun.chatapp.common.model.Result;
import com.yun.chatapp.common.config.RabbitMQConfig;
import com.yun.chatapp.relation.dao.FriendMapper;
import com.yun.chatapp.relation.dao.PrivateMessageMapper;
import com.yun.chatapp.relation.feign.UserServiceClient;
import com.yun.chatapp.common.model.MessageReadEvent;
import com.yun.chatapp.common.model.PrivateMessage;
import com.yun.chatapp.relation.model.Friend;
import com.yun.chatapp.relation.model.UserBriefVO;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class PrivateMessageService extends ServiceImpl<PrivateMessageMapper, PrivateMessage> {

    /** 会话内序列号在 Redis 中的自增键前缀：chat:seq:private:{relationKey} */
    private static final String SEQ_KEY_PREFIX = "chat:seq:private:";

    /** 会话级保存锁前缀：chat:lock:private:{relationKey}，同一会话串行落库 */
    private static final String SAVE_LOCK_PREFIX = "chat:lock:private:";

    /** 获取会话锁的最长等待时间（秒），避免发送高峰期无谓阻塞 */
    private static final long SAVE_LOCK_WAIT_SECONDS = 5;

    private final FriendMapper friendMapper;

    private final UserServiceClient userServiceClient;

    private final RabbitTemplate rabbitTemplate;

    private final StringRedisTemplate stringRedisTemplate;

    private final RedissonClient redissonClient;

    /**
     * 私聊历史消息：仅好友之间可查看，按会话内序列号正序返回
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
                .eq(PrivateMessage::getRelationKey, PrivateMessage.relationKey(userId, friendId))
                .orderByAsc(PrivateMessage::getSeqNo)
                .orderByAsc(PrivateMessage::getId));
    }

    private boolean isFriend(Long userId, Long friendId) {
        Long count = friendMapper.selectCount(new LambdaQueryWrapper<Friend>()
                .eq(Friend::getUserId, userId)
                .eq(Friend::getFriendId, friendId));
        return count != null && count > 0;
    }

    public void validatePrivateMessage(Long fromUserId, Long toUserId, String msgType, String content, String audio,
                                       String image, String file, String fileName, Long fileSize) {
        if (toUserId == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "缺少目标用户");
        }
        if (toUserId.equals(fromUserId)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "不能给自己发送消息");
        }
        String type = normalizeMsgType(msgType);
        if (PrivateMessage.MSG_TYPE_AUDIO.equals(type)) {
            if (!StringUtils.hasText(audio)) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "语音消息缺少音频文件");
            }
            return;
        }
        if (PrivateMessage.MSG_TYPE_IMAGE.equals(type)) {
            if (!StringUtils.hasText(image)) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "图片消息缺少图片文件");
            }
            return;
        }
        if (PrivateMessage.MSG_TYPE_FILE.equals(type)) {
            if (!StringUtils.hasText(file)) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "文件消息缺少文件");
            }
            return;
        }
        if (!StringUtils.hasText(content)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "消息内容不能为空");
        }
        if (SensitiveWordHelper.contains(content)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "消息包含违规词汇");
        }
    }

    private String normalizeMsgType(String msgType) {
        return StringUtils.hasText(msgType) ? msgType : PrivateMessage.MSG_TYPE_TEXT;
    }

    /**
     * 非文本消息的 content 统一存为可展示占位文案：会话列表与消息列表直接上屏，
     * 前端无需再按消息类型拼接文案；真实媒体信息存于 audio/image/file 等字段。
     */
    private String previewContent(String type, String content) {
        if (PrivateMessage.MSG_TYPE_AUDIO.equals(type)) {
            return "[语音消息]";
        }
        if (PrivateMessage.MSG_TYPE_IMAGE.equals(type)) {
            return "[图片]";
        }
        if (PrivateMessage.MSG_TYPE_FILE.equals(type)) {
            return "[文件]";
        }
        return content;
    }

    /**
     * 严谨新增私聊消息：以「会话关系键」为粒度加分布式锁，把「生成序列号 + 幂等校验 + 落库」
     * 串行化，杜绝并发下同一会话内消息乱序、序列重复或重复入库。
     * 序列号生成采用 Redis 原子自增 + 库内最大序列号双重检查，Redis 数据丢失时自动补齐基线。
     */
    public PrivateMessage savePrivateMessage(Long fromUserId, Long toUserId,
                                             String msgType, String content, String audio, Integer audioDuration,
                                             String image, String file, String fileName, Long fileSize) {
        validatePrivateMessage(fromUserId, toUserId, msgType, content, audio, image, file, fileName, fileSize);

        String relationKey = PrivateMessage.relationKey(fromUserId, toUserId);
        RLock lock = redissonClient.getLock(SAVE_LOCK_PREFIX + relationKey);
        try {
            if (!lock.tryLock(SAVE_LOCK_WAIT_SECONDS, TimeUnit.SECONDS)) {
                throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "消息发送排队中，请稍后重试");
            }
            Long seqNo = nextSeqNo(relationKey);

            // 幂等兜底：该序列号已存在说明本次保存已落库（如异常重入同一次保存），直接返回既存记录
            PrivateMessage existing = getOne(new LambdaQueryWrapper<PrivateMessage>()
                    .eq(PrivateMessage::getRelationKey, relationKey)
                    .eq(PrivateMessage::getSeqNo, seqNo)
                    .last("LIMIT 1"));
            if (existing != null) {
                return existing;
            }

            String type = normalizeMsgType(msgType);
            PrivateMessage message = PrivateMessage.builder()
                    .fromUserId(fromUserId)
                    .fromName(lookupNickname(fromUserId))
                    .toUserId(toUserId)
                    .content(previewContent(type, content))
                    .msgType(type)
                    .audio(audio)
                    .audioDuration(audioDuration)
                    .image(image)
                    .file(file)
                    .fileName(fileName)
                    .fileSize(fileSize)
                    .relationKey(relationKey)
                    .seqNo(seqNo)
                    .createTime(LocalDateTime.now())
                    .build();
            save(message);
            return message;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "消息发送被中断，请稍后重试");
        } finally {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    /**
     * 生成并返回该会话的下一消息序列号：Redis 原子自增为主、库内当前最大序列号为兜底，
     * 取两者较大值并回写 Redis，保证序列严格递增、不重复、不跳越库内已有最大值。
     */
    private Long nextSeqNo(String relationKey) {
        String key = SEQ_KEY_PREFIX + relationKey;
        long dbMax = maxSeqNo(relationKey);
        long redisNext = stringRedisTemplate.opsForValue().increment(key);
        long next = Math.max(redisNext, dbMax + 1);
        if (redisNext < next) {
            stringRedisTemplate.opsForValue().set(key, String.valueOf(next));
        }
        return next;
    }

    /** 查询该会话库内当前最大序列号（无消息时返回 0） */
    private long maxSeqNo(String relationKey) {
        PrivateMessage latest = getOne(new LambdaQueryWrapper<PrivateMessage>()
                .eq(PrivateMessage::getRelationKey, relationKey)
                .orderByDesc(PrivateMessage::getSeqNo)
                .last("LIMIT 1"));
        Long seqNo = latest == null ? null : latest.getSeqNo();
        return seqNo == null ? 0L : seqNo;
    }

    /**
     * 发送私聊：写路径上完成校验与落库，把已保存的消息发布到队列，由消费者负责推送。
     */
    public PrivateMessage sendPrivateMessage(Long fromUserId, Long toUserId,
                                             String msgType, String content, String audio, Integer audioDuration,
                                             String image, String file, String fileName, Long fileSize) {
        PrivateMessage saved = savePrivateMessage(fromUserId, toUserId, msgType, content, audio, audioDuration,
                image, file, fileName, fileSize);
        // 落库成功即代表已送达（DELIVERED），更新后再发布到队列，保证消费者拿到的是最新状态
        update(new LambdaUpdateWrapper<PrivateMessage>()
                .eq(PrivateMessage::getId, saved.getId())
                .set(PrivateMessage::getStatus, PrivateMessage.STATUS_DELIVERED));
        saved.setStatus(PrivateMessage.STATUS_DELIVERED);
        rabbitTemplate.convertAndSend(RabbitMQConfig.CHAT_EXCHANGE, RabbitMQConfig.ROUTING_USER, saved);
        return saved;
    }

    /**
     * 标记私聊已读：把好友发给我的、序列号不超过 lastId 的消息置为 READED，并向消息队列发送已读事件。
     * lastId 为前端回传的最近可见消息序列号；为空时标记全部未读消息（老客户端兼容）。
     */
    public void markAsRead(Long friendId, Long lastId) {
        Long userId = BaseContext.getCurrentId();
        if (friendId == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "缺少聊天对象");
        }
        if (!isFriend(userId, friendId)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "你们还不是好友，无法标记已读");
        }
        LambdaUpdateWrapper<PrivateMessage> wrapper = new LambdaUpdateWrapper<PrivateMessage>()
                .eq(PrivateMessage::getRelationKey, PrivateMessage.relationKey(userId, friendId))
                .eq(PrivateMessage::getFromUserId, friendId)
                .eq(PrivateMessage::getToUserId, userId)
                .ne(PrivateMessage::getStatus, PrivateMessage.STATUS_READED)
                .set(PrivateMessage::getStatus, PrivateMessage.STATUS_READED);
        if (lastId != null) {
            wrapper.le(PrivateMessage::getSeqNo, lastId);
        }
        update(wrapper);
        MessageReadEvent readEvent = new MessageReadEvent(
                userId, friendId, PrivateMessage.relationKey(userId, friendId), LocalDateTime.now(), lastId);
        rabbitTemplate.convertAndSend(RabbitMQConfig.CHAT_EXCHANGE, RabbitMQConfig.ROUTING_USER, readEvent);
    }

    private String lookupNickname(Long userId) {
        Result<Map<Long, UserBriefVO>> result = userServiceClient.listBriefByUserIds(List.of(userId));
        Map<Long, UserBriefVO> briefMap = result == null ? null : result.getData();
        UserBriefVO brief = briefMap == null ? null : briefMap.get(userId);
        String nickname = brief == null ? null : brief.nickname();
        return StringUtils.hasText(nickname) ? nickname : "成员";
    }
}