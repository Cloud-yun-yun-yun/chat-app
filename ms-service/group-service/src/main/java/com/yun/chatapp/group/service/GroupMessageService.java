package com.yun.chatapp.group.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.github.houbb.sensitive.word.core.SensitiveWordHelper;
import com.yun.chatapp.common.config.RabbitMQConfig;
import com.yun.chatapp.common.context.BaseContext;
import com.yun.chatapp.common.hadndler.BusinessException;
import com.yun.chatapp.common.model.GroupMessage;
import com.yun.chatapp.common.model.GroupMessageDTO;
import com.yun.chatapp.common.model.Result;
import com.yun.chatapp.group.dao.GroupMemberMapper;
import com.yun.chatapp.group.dao.GroupMessageMapper;
import com.yun.chatapp.group.feign.UserServiceClient;
import com.yun.chatapp.group.model.GroupMember;
import com.yun.chatapp.group.model.GroupReadCountVO;
import com.yun.chatapp.group.model.UserBriefVO;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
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
public class GroupMessageService extends ServiceImpl<GroupMessageMapper, GroupMessage> {

    /** 群内消息序列号在 Redis 中的自增键前缀：chat:seq:group:{groupId} */
    private static final String SEQ_KEY_PREFIX = "chat:seq:group:";

    /** 群级保存锁前缀：chat:lock:group:{groupId}，同一群聊串行落库 */
    private static final String SAVE_LOCK_PREFIX = "chat:lock:group:";

    /** 获取群聊锁的最大等待时间（秒），避免发送高峰期无谓阻塞 */
    private static final long SAVE_LOCK_WAIT_SECONDS = 5;

    /** 群成员已读游标在 Redis 中的哈希键前缀：chat:read:group:{groupId}，字段为 userId，值为已读的最新消息序列号 seqNo */
    private static final String READ_KEY_PREFIX = "chat:read:group:";

    private final GroupMemberMapper groupMemberMapper;

    private final UserServiceClient userServiceClient;

    private final RabbitTemplate rabbitTemplate;

    private final StringRedisTemplate stringRedisTemplate;

    private final RedissonClient redissonClient;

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
     * 严谨新增群聊消息：以群 id 为粒度加分布式锁，把「生成序列号 + 幂等校验 + 落库」串行化，
     * 杜绝并发下同一群聊消息乱序、序列重复或重复入库。已读数量初始为 1，即发送者本人已读。
     * 序列号生成采用 Redis 原子自增 + 库内最大序列号双重检查，Redis 数据丢失时自动补齐基线。
     */
    public GroupMessage saveGroupMessage(Long userId, Long groupId,
                                         String msgType, String content, String audio, Integer audioDuration,
                                         String image, String file, String fileName, Long fileSize) {
        checkMember(groupId, userId);
        String type = normalizeMsgType(msgType);
        if (GroupMessage.MSG_TYPE_AUDIO.equals(type)) {
            if (!StringUtils.hasText(audio)) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "语音消息缺少音频文件");
            }
        } else if (GroupMessage.MSG_TYPE_IMAGE.equals(type)) {
            if (!StringUtils.hasText(image)) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "图片消息缺少图片文件");
            }
        } else if (GroupMessage.MSG_TYPE_FILE.equals(type)) {
            if (!StringUtils.hasText(file)) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "文件消息缺少文件");
            }
        } else {
            if (!StringUtils.hasText(content)) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "消息内容不能为空");
            }
            if (SensitiveWordHelper.contains(content)) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "消息包含违规词汇");
            }
        }

        RLock lock = redissonClient.getLock(SAVE_LOCK_PREFIX + groupId);
        try {
            if (!lock.tryLock(SAVE_LOCK_WAIT_SECONDS, TimeUnit.SECONDS)) {
                throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "消息发送排队中，请稍后重试");
            }
            Long seqNo = nextSeqNo(groupId);

            // 幂等兜底：该序列号已存在说明本次保存已落库（如异常重入同一次保存），直接返回既存记录
            GroupMessage existing = getOne(new LambdaQueryWrapper<GroupMessage>()
                    .eq(GroupMessage::getGroupId, groupId)
                    .eq(GroupMessage::getSeqNo, seqNo)
                    .last("LIMIT 1"));
            if (existing != null) {
                return existing;
            }

            GroupMessage message = GroupMessage.builder()
                    .groupId(groupId)
                    .senderId(userId)
                    .senderName(lookupGroupNickname(groupId, userId))
                    .content(previewContent(type, content))
                    .msgType(type)
                    .audio(audio)
                    .audioDuration(audioDuration)
                    .image(image)
                    .file(file)
                    .fileName(fileName)
                    .fileSize(fileSize)
                    .seqNo(seqNo)
                    .readCount(1L)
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
     * 生成并返回该群聊的下一消息序列号：Redis 原子自增为主、库内当前最大序列号为兜底，
     * 取两者较大值并回写 Redis，保证序列严格递增、不重复、不跳越库内已有最大值。
     */
    private Long nextSeqNo(Long groupId) {
        String key = SEQ_KEY_PREFIX + groupId;
        long dbMax = maxSeqNo(groupId);
        long redisNext = stringRedisTemplate.opsForValue().increment(key);
        long next = Math.max(redisNext, dbMax + 1);
        if (redisNext < next) {
            stringRedisTemplate.opsForValue().set(key, String.valueOf(next));
        }
        return next;
    }

    /** 查询该群库内当前最大序列号（无消息时返回 0） */
    private long maxSeqNo(Long groupId) {
        GroupMessage latest = getOne(new LambdaQueryWrapper<GroupMessage>()
                .eq(GroupMessage::getGroupId, groupId)
                .orderByDesc(GroupMessage::getSeqNo)
                .last("LIMIT 1"));
        Long seqNo = latest == null ? null : latest.getSeqNo();
        return seqNo == null ? 0L : seqNo;
    }

    /**
     * 发送群聊消息：写路径上完成校验与落库，再查库算出接收者集合（群成员去掉发送者本人），
     * 组装成统一的 MQ 传输体发布到队列。消费端只拿 receiverIds 跟本机内存在线表配对推送，
     * 不再查库，也不再通过 Feign 反查群成员。
     */
    public GroupMessage sendGroupMessage(Long userId, Long groupId,
                                         String msgType, String content, String audio, Integer audioDuration,
                                         String image, String file, String fileName, Long fileSize) {
        GroupMessage saved = saveGroupMessage(userId, groupId, msgType, content, audio, audioDuration,
                image, file, fileName, fileSize);
        List<Long> receiverIds = listMemberIds(groupId).stream()
                .filter(id -> !id.equals(userId))
                .toList();
        GroupMessageDTO dto = GroupMessageDTO.builder()
                .type(GroupMessageDTO.TYPE_CHAT)
                .receiverIds(receiverIds)
                .id(saved.getId())
                .groupId(saved.getGroupId())
                .senderId(saved.getSenderId())
                .senderName(saved.getSenderName())
                .content(saved.getContent())
                .msgType(saved.getMsgType())
                .audio(saved.getAudio())
                .audioDuration(saved.getAudioDuration())
                .image(saved.getImage())
                .fileName(saved.getFileName())
                .file(saved.getFile())
                .fileSize(saved.getFileSize())
                .seqNo(saved.getSeqNo())
                .readCount(saved.getReadCount())
                .createTime(saved.getCreateTime())
                .build();
        rabbitTemplate.convertAndSend(RabbitMQConfig.CHAT_EXCHANGE, RabbitMQConfig.ROUTING_GROUP, dto);
        return saved;
    }

    private String normalizeMsgType(String msgType) {
        return StringUtils.hasText(msgType) ? msgType : GroupMessage.MSG_TYPE_TEXT;
    }

    /**
     * 非文本消息的 content 统一存为可展示占位文案：会话列表与消息列表直接上屏，
     * 前端无需再按消息类型拼接文案；真实媒体信息存于 audio/image/file 等字段。
     */
    private String previewContent(String type, String content) {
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
     * 标记群聊已读：用 Redis 哈希表维护每个群成员的已读游标。
     * 键 chat:read:group:{groupId}，字段为用户 id，值为已读的最新消息序列号 seqNo（游标统一为序列号口径）。
     * 前端传入 lastMessageId（消息主键）后先查库换算为 seqNo 再写入，仅当换算后的序列号大于已存游标时才更新；
     * 更新后发送群已读事件到消息队列，由消费端推送给群内其他成员，实时刷新最后一条消息的已读人数。
     */
    public void markGroupRead(Long groupId, Long lastMessageId) {
        Long userId = BaseContext.getCurrentId();
        checkMember(groupId, userId);
        if (lastMessageId == null) {
            return;
        }
        GroupMessage readMessage = getById(lastMessageId);
        if (readMessage == null || !groupId.equals(readMessage.getGroupId()) || readMessage.getSeqNo() == null) {
            return;
        }
        long lastSeq = readMessage.getSeqNo();
        String key = READ_KEY_PREFIX + groupId;
        String field = String.valueOf(userId);
        String stored = (String) stringRedisTemplate.opsForHash().get(key, field);
        long storedCursor = stored == null || !StringUtils.hasText(stored) ? 0L : Long.parseLong(stored);
        if (lastSeq <= storedCursor) {
            return;
        }
        stringRedisTemplate.opsForHash().put(key, field, String.valueOf(lastSeq));
        // 与群消息一致：业务层查库算出接收者（群成员去掉已读者本人），
        // 统一封装成 GroupMessageDTO 发到队列，由消费端跟内存表配对推送。
        List<Long> receiverIds = listMemberIds(groupId).stream()
                .filter(id -> !id.equals(userId))
                .toList();
        GroupMessageDTO dto = GroupMessageDTO.builder()
                .type(GroupMessageDTO.TYPE_READ)
                .receiverIds(receiverIds)
                .groupId(groupId)
                .senderId(userId)
                .id(lastMessageId)
                .lastMsgId(lastMessageId)
                .createTime(LocalDateTime.now())
                .build();
        rabbitTemplate.convertAndSend(RabbitMQConfig.CHAT_EXCHANGE, RabbitMQConfig.ROUTING_GROUP, dto);
    }

    /**
     * 批量统计群聊未读数：未读 = 群最大序列号（chat:seq:group:{groupId} 自增键） - 我方已读序列号（chat:read:group:{groupId} 哈希）。
     * 纯 Redis 计算，无数据库查询，与单机版实现及其已读人数统计共用同一游标口径。
     */
    public Map<Long, Long> listUnreadCounts(Long userId, Collection<Long> groupIds) {
        Map<Long, Long> result = new HashMap<>();
        for (Long gid : groupIds) {
            String maxSeqStr = stringRedisTemplate.opsForValue().get(SEQ_KEY_PREFIX + gid);
            long maxSeq = maxSeqStr == null ? 0L : Long.parseLong(maxSeqStr.trim());
            String stored = (String) stringRedisTemplate.opsForHash().get(READ_KEY_PREFIX + gid, String.valueOf(userId));
            long readSeq = stored == null ? 0L : Long.parseLong(stored.trim());
            result.put(gid, Math.max(maxSeq - readSeq, 0L));
        }
        return result;
    }

    /**
     * 查询群消息已读人数（权威接口）：已读数量根据 Redis 哈希表实时计算——
     * 前端传入 lastMessageId（消息主键）先查库换算为 seqNo，统计已读游标不小于该序列号的群成员数，
     * 与未读统计的游标语义完全一致。返回的 messageId 供前端按 id 覆盖对应消息。
     * 历史消息列表仍直接使用数据库里的 readCount 字段，不做实时计算。
     */
    public GroupReadCountVO countGroupRead(Long groupId, Long lastMessageId) {
        checkMember(groupId, BaseContext.getCurrentId());
        Long readCount = 0L;
        if (lastMessageId != null) {
            GroupMessage message = getById(lastMessageId);
            if (message != null && groupId.equals(message.getGroupId()) && message.getSeqNo() != null) {
                Long lastSeq = message.getSeqNo();
                Map<Object, Object> entries = stringRedisTemplate.opsForHash().entries(READ_KEY_PREFIX + groupId);
                readCount = entries.values().stream()
                        .map(v -> Long.parseLong(String.valueOf(v)))
                        .filter(cursor -> cursor >= lastSeq)
                        .count();
            }
        }
        return GroupReadCountVO.builder()
                .messageId(lastMessageId)
                .readCount(readCount)
                .build();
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
        List<Long> userIds = new ArrayList<>();
        userIds.add(userId);
        Result<Map<Long, UserBriefVO>> result = userServiceClient.listBriefByUserIds(userIds);
        Map<Long, UserBriefVO> briefMap = result == null || result.getData() == null
                ? Map.of() : result.getData();
        UserBriefVO brief = briefMap.get(userId);
        String nickname = brief == null ? null : brief.nickname();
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
        Result<Map<Long, UserBriefVO>> result = userServiceClient.listBriefByUserIds(new ArrayList<>(ids));
        Map<Long, UserBriefVO> briefMap = result == null || result.getData() == null
                ? Map.of() : result.getData();
        Map<Long, String> nicknameMap = briefMap.entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue().nickname()));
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