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
@TableName("group_info")
public class GroupInfo {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String groupName;

    private Long groupOwner;

    private String inviteCode;

    private LocalDateTime createTime;
}