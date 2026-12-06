package com.yun.chatapp.relation.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.yun.chatapp.common.context.BaseContext;
import com.yun.chatapp.common.hadndler.BusinessException;
import com.yun.chatapp.common.model.Result;
import com.yun.chatapp.relation.dao.FriendMapper;
import com.yun.chatapp.relation.dao.FriendRequestMapper;
import com.yun.chatapp.relation.dao.PrivateMessageMapper;
import com.yun.chatapp.relation.feign.UserServiceClient;
import com.yun.chatapp.relation.model.Friend;
import com.yun.chatapp.relation.model.FriendRequest;
import com.yun.chatapp.relation.model.FriendRequestVO;
import com.yun.chatapp.relation.model.FriendSearchVO;
import com.yun.chatapp.relation.model.FriendVO;
import com.yun.chatapp.relation.model.HandleFriendRequestDTO;
import com.yun.chatapp.common.model.PrivateMessage;
import com.yun.chatapp.relation.model.SendFriendRequestDTO;
import com.yun.chatapp.relation.model.UserBriefVO;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class FriendService extends ServiceImpl<FriendMapper, Friend> {

    private static final int REQUEST_PENDING = 0;
    private static final int REQUEST_ACCEPTED = 1;
    private static final int REQUEST_REJECTED = 2;

    private final UserServiceClient userServiceClient;
    private final FriendRequestMapper friendRequestMapper;
    private final PrivateMessageMapper privateMessageMapper;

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

        Map<Long, UserBriefVO> briefMap = loadBriefs(List.copyOf(friendIds));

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
                    PrivateMessage lastMine = findLastMine(userId, friendId);
                    UserBriefVO brief = briefMap.get(friendId);
                    return FriendVO.builder()
                            .friendId(friendId)
                            .nickname(brief == null ? "好友" : brief.nickname())
                            .avatar(brief == null ? null : brief.avatar())
                            .lastMessage(latest == null ? null : latest.getContent())
                            .lastMessageTime(latest == null ? null : latest.getCreateTime())
                            .lastMessageId(latest == null ? null : latest.getSeqNo())
                            // 会话列表"已读"标记基于我发出的最后一条消息的状态
                            .lastMessageStatus(lastMine == null ? null : lastMine.getStatus())
                            .unreadCount(unreadMap.getOrDefault(friendId, 0L))
                            .build();
                })
                .sorted(java.util.Comparator
                        .comparing(FriendVO::lastMessageTime,
                                java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder())))
                .toList();
    }

    /**
     * 按手机号搜索用户，返回是否已是好友 / 是否已发送过申请
     */
    public FriendSearchVO searchUser(String phone) {
        Long userId = BaseContext.getCurrentId();
        if (!StringUtils.hasText(phone)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "请输入手机号");
        }
        UserBriefVO target = getBriefByPhone(phone);
        if (target == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "未找到该手机号对应的用户");
        }

        boolean isSelf = target.id().equals(userId);
        boolean isFriend = isSelf ? false : isFriend(userId, target.id());
        boolean requestSent = isSelf ? false : hasPendingRequest(userId, target.id());
        return FriendSearchVO.builder()
                .userId(target.id())
                .nickname(target.nickname())
                .avatar(target.avatar())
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
        UserBriefVO target = getBriefByPhone(dto.phone());
        if (target == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "未找到该手机号对应的用户");
        }
        if (target.id().equals(userId)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "不能添加自己为好友");
        }
        if (isFriend(userId, target.id())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "你们已经是好友了");
        }
        if (hasPendingRequest(userId, target.id())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "已发送过申请，等待对方处理");
        }

        UserBriefVO me = loadBriefs(List.of(userId)).get(userId);
        friendRequestMapper.insert(FriendRequest.builder()
                .fromUserId(userId)
                .fromName(me == null ? null : me.nickname())
                .toUserId(target.id())
                .message(StringUtils.hasText(dto.message()) ? dto.message() : "")
                .status(REQUEST_PENDING)
                .createTime(LocalDateTime.now())
                .build());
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
        Map<Long, UserBriefVO> briefMap = loadBriefs(List.copyOf(ids));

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
                            .createTime(r.getCreateTime())
                            .build();
                })
                .toList();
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

    /** 按 id 批量拉取用户简要信息（user-service 唯一数据源，Feign 调用） */
    private Map<Long, UserBriefVO> loadBriefs(List<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        Result<Map<Long, UserBriefVO>> result = userServiceClient.listBriefByUserIds(userIds);
        return result == null || result.getData() == null ? Map.of() : result.getData();
    }

    /** 按手机号精确查询用户简要信息（user-service 内部接口） */
    private UserBriefVO getBriefByPhone(String phone) {
        try {
            Result<UserBriefVO> result = userServiceClient.getBriefByPhone(phone);
            if (result == null || !Integer.valueOf(1).equals(result.getCode())) {
                throw new BusinessException(HttpStatus.BAD_REQUEST,
                        result != null && result.getMsg() != null ? result.getMsg() : "用户查询失败");
            }
            return result.getData();
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "用户服务暂时不可用");
        }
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

    // 我发给某好友的最后一条消息：会话列表"已读"标记以此为准
    private PrivateMessage findLastMine(Long userId, Long friendId) {
        return privateMessageMapper.selectOne(new LambdaQueryWrapper<PrivateMessage>()
                .eq(PrivateMessage::getRelationKey, PrivateMessage.relationKey(userId, friendId))
                .eq(PrivateMessage::getFromUserId, userId)
                .eq(PrivateMessage::getToUserId, friendId)
                .orderByDesc(PrivateMessage::getSeqNo)
                .orderByDesc(PrivateMessage::getId)
                .last("LIMIT 1"));
    }
}