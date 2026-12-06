package com.yun.chatapp.user.model;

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
@TableName("app_user")
public class User implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String phone;

    private String nickname;

    private LocalDateTime createTime;

    private String avatar;
}