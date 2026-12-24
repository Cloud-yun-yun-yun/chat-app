package com.yun.chatapp.modules.friend.model;

import java.time.LocalDateTime;

/**
 * 私聊已读事件：接收方标记某会话已读后发送，走 chat.user 队列。
 * 消费端 WSS 推送暂未实现，预留。
 */
public record MessageReadEvent(
        Long fromUserId,
        Long toUserId,
        String relationKey,
        LocalDateTime readTime,
        Long lastMsgId) {}