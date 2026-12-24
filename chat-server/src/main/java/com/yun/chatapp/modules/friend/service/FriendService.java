package com.yun.chatapp.modules.friend.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.yun.chatapp.common.config.RabbitMQConfig;
import com.yun.chatapp.common.context.BaseContext;
import com.yun.chatapp.common.hadndler.BusinessException;
import com.yun.chatapp.modules.friend.dao.FriendMapper;
import com.yun.chatapp.modules.friend.dao.FriendRequestMapper;
import com.yun.chatapp.modules.friend.dao.PrivateMessageMapper;
import com.yun.chatapp.modules.friend.model.Friend;
import com.yun.chatapp.modules.friend.model.FriendRequest;
import com.yun.chatapp.modules.friend.model.FriendRequestVO;
import com.yun.chatapp.modules.friend.model.FriendSearchVO;
import com.yun.chatapp.modules.friend.model.FriendVO;
import com.yun.chatapp.modules.friend.model.HandleFriendRequestDTO;
import com.yun.chatapp.modules.friend.model.PrivateMessage;
import com.yun.chatapp.modules.friend.model.SendFriendRequestDTO;
import com.yun.chatapp.modules.user.model.User;
import com.yun.chatapp.modules.user.model.UserBriefVO;
import com.yun.chatapp.modules.user.service.UserService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Slf4j
@Service
@RequiredArgsConstructor
public class FriendService extends ServiceImpl<FriendMapper, Friend> {

    private static final int REQUEST_PENDING = 0;
    private static final int REQUEST_ACCEPTED = 1;
    private static final int REQUEST_REJECTED = 2;

    /** 接收者已读：0=未读 1=已读 */
    private static final int REQUEST_UNREAD = 0;
    private static final int REQUEST_READ = 1;

    /** 同意好友申请后自动发送的默认打招呼消息 */
    private static final String DEFAULT_GREETING = "我们已成功添加为好友，现在可以开始聊天啦~";

    private final UserService userService;
    private final FriendRequestMapper friendRequestMapper;
    private final PrivateMessageMapper privateMessageMapper;
    private final PrivateMessageService privateMessageService;
    private final RabbitTemplate rabbitTemplate;

    public List<FriendVO> listFriends() {
        Long userId = BaseContext.getCurrentId();

        // 我的好友关系：user_id = me 或 friend_id = me 都是好友
        List<Friend> relations = list(new LambdaQueryWrapper<Friend>()
                .eq(Friend::getUserId, userId)
                .or()
                .eq(Friend::getFriendId, userId));

        // 提取好友 id（对端），并去重
        Set<Long> friendIds = relations.stream()
                .map(f -> f.getUserId().equals(userId) ? f.getFriendId() : f.getUserId())
                .collect(Collectors.toSet());
        if (friendIds.isEmpty()) {
            return List.of();
        }

        Map<Long, UserBriefVO> briefMap = userService.listBriefByUserIds(List.copyOf(friendIds));

        // 批量统计每个好友发给我的未读消息数：to=me、from=friend、status != READED
        Map<Long, Long> unreadMap = privateMessageMapper.selectList(
                        new LambdaQueryWrapper<PrivateMessage>()
                                .eq(PrivateMessage::getToUserId, userId)
                                .ne(PrivateMessage::getStatus, PrivateMessage.STATUS_READED))
                .stream()
                .collect(Collectors.groupingBy(PrivateMessage::getFromUserId, Collectors.counting()));

        return friendIds.stream()
                .map(friendId -> {
                    PrivateMessage latest = findLatest(userId, friendId);
                    UserBriefVO brief = briefMap.get(friendId);
                    // 只有当"会话最后一条消息"是我发出的时，才返回发送状态用于"已读/未读"标记；
                    // 最后一条是对方发出的则返回 null，避免把"我发出的最后一条"状态错误展示在对方消息上
                    boolean lastIsMine = latest != null && latest.getFromUserId().equals(userId);
                    return FriendVO.builder()
                            .friendId(friendId)
                            .nickname(brief == null ? "好友" : brief.nickname())
                            .avatar(brief == null ? null : brief.avatar())
                            .lastMessage(latest == null ? null : previewText(latest))
                            .lastMessageType(latest == null ? null : latest.getMsgType())
                            .lastMessageTime(latest == null ? null : latest.getCreateTime())
                            .lastMessageId(latest == null ? null : latest.getSeqNo())
                            .lastMessageStatus(lastIsMine ? latest.getStatus() : null)
                            .unreadCount(unreadMap.getOrDefault(friendId, 0L))
                            .build();
                })
                .sorted(java.util.Comparator
                        .comparing(FriendVO::lastMessageTime,
                                java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder())))
                .toList();
    }

    /** 会话最后一条消息的预览文案：新数据落库时 content 已是占位文本；存量媒体消息 content 可能为空，按消息类型兜底，避免前端误判为语音。 */
    private String previewText(PrivateMessage latest) {
        String content = latest.getContent();
        if (StringUtils.hasText(content)) {
            return content;
        }
        String type = latest.getMsgType();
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
     * 按手机号搜索用户，返回是否已是好友 / 是否已发送过申请
     */
    public FriendSearchVO searchUser(String phone) {
        Long userId = BaseContext.getCurrentId();
        if (!StringUtils.hasText(phone)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "请输入手机号");
        }
        User target = userService.getOne(new LambdaQueryWrapper<User>()
                .eq(User::getPhone, phone));
        if (target == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "未找到该手机号对应的用户");
        }

        boolean isSelf = target.getId().equals(userId);
        boolean isFriend = isSelf ? false : isFriend(userId, target.getId());
        boolean requestSent = isSelf ? false : hasPendingRequest(userId, target.getId());
        return FriendSearchVO.builder()
                .userId(target.getId())
                .nickname(target.getNickname())
                .avatar(target.getAvatar())
                .isSelf(isSelf)
                .isFriend(isFriend)
                .requestSent(requestSent)
                .build();
    }

    /**
     * 发送好友申请（通过手机号定位目标用户）
     */
    @Transactional
    public String sendRequest(SendFriendRequestDTO dto) {
        Long userId = BaseContext.getCurrentId();
        if (!StringUtils.hasText(dto.phone())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "请输入手机号");
        }
        User target = userService.getOne(new LambdaQueryWrapper<User>()
                .eq(User::getPhone, dto.phone()));
        if (target == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "未找到该手机号对应的用户");
        }
        if (target.getId().equals(userId)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "不能添加自己为好友");
        }
        if (isFriend(userId, target.getId())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "你们已经是好友了");
        }
        if (hasPendingRequest(userId, target.getId())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "已发送过申请，等待对方处理");
        }

        User me = userService.getById(userId);
        FriendRequest request = FriendRequest.builder()
                .fromUserId(userId)
                .fromName(me == null ? null : me.getNickname())
                .toUserId(target.getId())
                .message(StringUtils.hasText(dto.message()) ? dto.message() : "")
                .status(REQUEST_PENDING)
                .toUserRead(REQUEST_UNREAD)
                .createTime(LocalDateTime.now())
                .build();
        friendRequestMapper.insert(request);

        // 申请落库后发布到 notice 队列，由消费端推送实时通知给接收方
        rabbitTemplate.convertAndSend(RabbitMQConfig.CHAT_EXCHANGE, RabbitMQConfig.ROUTING_NOTICE, request);
        log.info("好友申请已发布到通知队列：from={}, to={}", userId, target.getId());
        return "好友申请已发送";
    }

    /**
     * 好友申请列表：我收到的（IN）+ 我发出的（OUT），按时间倒序。
     * 状态统一 0=待处理 1=已同意 2=已拒绝。
     */
    public List<FriendRequestVO> listFriendRequests() {
        Long userId = BaseContext.getCurrentId();
        List<FriendRequest> requests = friendRequestMapper.selectList(
                new LambdaQueryWrapper<FriendRequest>()
                        .and(w -> w.eq(FriendRequest::getFromUserId, userId)
                                .or()
                                .eq(FriendRequest::getToUserId, userId))
                        .orderByDesc(FriendRequest::getCreateTime));

        if (requests.isEmpty()) {
            return List.of();
        }
        Set<Long> ids = requests.stream()
                .flatMap(r -> List.of(r.getFromUserId(), r.getToUserId()).stream())
                .collect(Collectors.toSet());
        Map<Long, UserBriefVO> briefMap = userService.listBriefByUserIds(List.copyOf(ids));

        return requests.stream()
                .map(r -> {
                    boolean inbound = r.getToUserId().equals(userId);
                    UserBriefVO fromBrief = briefMap.get(r.getFromUserId());
                    UserBriefVO toBrief = briefMap.get(r.getToUserId());
                    return FriendRequestVO.builder()
                            .requestId(r.getId())
                            .direction(inbound ? "IN" : "OUT")
                            .fromUserId(r.getFromUserId())
                            .fromName(fromBrief == null ? r.getFromName() : fromBrief.nickname())
                            .fromAvatar(fromBrief == null ? null : fromBrief.avatar())
                            .toUserId(r.getToUserId())
                            .toName(toBrief == null ? null : toBrief.nickname())
                            .toAvatar(toBrief == null ? null : toBrief.avatar())
                            .message(r.getMessage())
                            .status(r.getStatus())
                            .toUserRead(r.getToUserRead())
                            .createTime(r.getCreateTime())
                            .build();
                })
                .toList();
    }

    /**
     * 接收方标记收到的申请为已读：仅针对我收到的且尚未读取的处理中申请
     */
    public int markRequestsRead() {
        Long userId = BaseContext.getCurrentId();
        return friendRequestMapper.update(
                null,
                new LambdaUpdateWrapper<FriendRequest>()
                        .eq(FriendRequest::getToUserId, userId)
                        .eq(FriendRequest::getStatus, REQUEST_PENDING)
                        .eq(FriendRequest::getToUserRead, REQUEST_UNREAD)
                        .set(FriendRequest::getToUserRead, REQUEST_READ));
    }

    /**
     * 处理好友申请：接受则双向建立好友关系；拒绝仅更新状态
     */
    @Transactional
    public String handleRequest(HandleFriendRequestDTO dto) {
        Long userId = BaseContext.getCurrentId();
        if (dto.requestId() == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "缺少申请单号");
        }
        FriendRequest request = friendRequestMapper.selectById(dto.requestId());
        if (request == null || !request.getToUserId().equals(userId)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "申请不存在");
        }
        if (request.getStatus() != REQUEST_PENDING) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "该申请已处理过了");
        }

        LocalDateTime now = LocalDateTime.now();
        request.setHandleTime(now);

        if (Boolean.TRUE.equals(dto.accept())) {
            request.setStatus(REQUEST_ACCEPTED);
            // 双向写入好友关系
            if (!isFriend(userId, request.getFromUserId())) {
                save(Friend.builder().userId(userId).friendId(request.getFromUserId()).createTime(now).build());
                save(Friend.builder().userId(request.getFromUserId()).friendId(userId).createTime(now).build());
            }
            friendRequestMapper.updateById(request);
            // 同意后，接收方作为发送方，走私聊队列发送默认打招呼消息给申请方
            try {
                privateMessageService.sendPrivateMessage(
                        userId, request.getFromUserId(), PrivateMessage.MSG_TYPE_TEXT, DEFAULT_GREETING,
                        null, null, null, null, null, null);
            } catch (Exception e) {
                log.error("同意好友申请后发送打招呼消息失败：from={}, to={}", userId, request.getFromUserId(), e);
            }
            return "已同意，你们现在可以聊天了";
        }

        request.setStatus(REQUEST_REJECTED);
        friendRequestMapper.updateById(request);
        return "已拒绝该申请";
    }

    @Transactional
    public String removeFriend(Long friendId) {
        Long userId = BaseContext.getCurrentId();
        if (friendId == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "缺少目标用户");
        }
        remove(new LambdaQueryWrapper<Friend>()
                .eq(Friend::getUserId, userId)
                .eq(Friend::getFriendId, friendId));
        remove(new LambdaQueryWrapper<Friend>()
                .eq(Friend::getUserId, friendId)
                .eq(Friend::getFriendId, userId));
        return "删除成功";
    }

    private boolean isFriend(Long userId, Long friendId) {
        Long count = count(new LambdaQueryWrapper<Friend>()
                .eq(Friend::getUserId, userId)
                .eq(Friend::getFriendId, friendId));
        return count > 0;
    }

    private boolean hasPendingRequest(Long fromUserId, Long toUserId) {
        Long count = friendRequestMapper.selectCount(new LambdaQueryWrapper<FriendRequest>()
                .eq(FriendRequest::getFromUserId, fromUserId)
                .eq(FriendRequest::getToUserId, toUserId)
                .eq(FriendRequest::getStatus, REQUEST_PENDING));
        return count > 0;
    }

    private PrivateMessage findLatest(Long userId, Long friendId) {
        return privateMessageMapper.selectOne(new LambdaQueryWrapper<PrivateMessage>()
                .eq(PrivateMessage::getRelationKey, PrivateMessage.relationKey(userId, friendId))
                .orderByDesc(PrivateMessage::getSeqNo)
                .orderByDesc(PrivateMessage::getId)
                .last("LIMIT 1"));
    }
}