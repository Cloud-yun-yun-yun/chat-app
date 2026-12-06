package com.yun.chatapp.common.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 私聊消息：跨服务消息契约，同时是关系服务落库的数据库实体。
 * 字段与单机版 com.yun.chatapp.modules.friend.model.PrivateMessage 完全一致，
 * 生产端（relation-service）与消费端（websocket-service）共用同一类型，无需类型映射。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("private_message")
public class PrivateMessage implements Serializable {

    /** 处理中：消息已写入队列待投递 */
    public static final String STATUS_PENDING = "PENDING";

    /** 已送达：消息已推送给接收方 */
    public static final String STATUS_DELIVERED = "DELIVERED";

    /** 已读：接收方已读 */
    public static final String STATUS_READED = "READED";

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long fromUserId;

    private String fromName;

    private Long toUserId;

    private String content;

    /** 送达状态，默认处理中，new 与 builder 两种方式都生效 */
    @Builder.Default
    private String status = STATUS_PENDING;

    /** 会话关系键：小 id:大 id，收发方向互换后值不变 */
    private String relationKey;

    /** 会话内消息序列号：同一关系键下递增排序，一条会话内所有消息的有效排序 id */
    private Long seqNo;

    private LocalDateTime createTime;

    /** 生成会话关系键：小 id:大 id，方向无关 */
    public static String relationKey(Long a, Long b) {
        return Math.min(a, b) + ":" + Math.max(a, b);
    }
}