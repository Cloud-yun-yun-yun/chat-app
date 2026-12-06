package com.yun.chatapp.relation.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("friend_request")
public class FriendRequest implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long fromUserId;

    private String fromName;

    private Long toUserId;

    private String message;

    /** 0=待处理 1=已同意 2=已拒绝 */
    private Integer status;

    /** 接收者是否已读：0=未读 1=已读（to_user_id 角度看这条申请是否已查看） */
    private Integer toUserRead;

    private LocalDateTime createTime;

    private LocalDateTime handleTime;
}