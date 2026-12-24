package com.yun.chatapp.modules.friend.model;

import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 好友申请：单机版契约（backend 发布，__TypeId__ = com.yun.chatapp.modules.friend.model.FriendRequest）。
 * 字段与线上完全一致；去掉 MyBatis 注解（本服务只读 MQ、不落库）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FriendRequest {

    private Long id;
    private Long fromUserId;
    private String fromName;
    private Long toUserId;
    private String message;
    private Integer status;
    private Integer toUserRead;
    private LocalDateTime createTime;
    private LocalDateTime handleTime;
}
