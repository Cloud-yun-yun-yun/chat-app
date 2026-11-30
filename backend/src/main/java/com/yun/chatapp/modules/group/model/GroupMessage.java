package com.yun.chatapp.modules.group.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("group_message")
public class GroupMessage {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long groupId;

    private Long senderId;

    private String senderName;

    private String content;

    /** 会话内消息序列号：同一群组下递增排序，群内所有消息的有效排序 id */
    private Long seqNo;

    private LocalDateTime createTime;
}