package com.yun.collab.modules.user.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yun.collab.modules.user.model.User;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface UserMapper extends BaseMapper<User> {
}