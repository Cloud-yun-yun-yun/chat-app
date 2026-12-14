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

    /** 消息类型：文本 */
    public static final String MSG_TYPE_TEXT = "TEXT";

    /** 消息类型：语音 */
    public static final String MSG_TYPE_AUDIO = "AUDIO";

    /** 消息类型：图片 */
    public static final String MSG_TYPE_IMAGE = "IMAGE";

    /** 消息类型：文件 */
    public static final String MSG_TYPE_FILE = "FILE";

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long fromUserId;

    private String fromName;

    private Long toUserId;

    private String content;

    /** 消息类型：TEXT=文本 AUDIO=语音 IMAGE=图片 FILE=文件，默认文本 */
    @Builder.Default
    private String msgType = MSG_TYPE_TEXT;

    /** 语音文件 key：消息类型为 AUDIO 时必填，如 audio/xxx.m4a */
    private String audio;

    /** 语音时长（秒）：消息类型为 AUDIO 时使用，用于播放气泡展示 */
    private Integer audioDuration;

    /** 图片文件 key：消息类型为 IMAGE 时必填，用于回显，如 image/xxx.png */
    private String image;

    /** 原始文件名（含后缀）：消息类型为 FILE 时必填，前端文件卡片展示 */
    private String fileName;

    /** 文件 key：消息类型为 FILE 时必填，预览/下载路径，如 file/xxx.pdf */
    private String file;

    /** 文件大小（字节）：消息类型为 FILE 时使用，前端文件卡片展示 */
    private Long fileSize;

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