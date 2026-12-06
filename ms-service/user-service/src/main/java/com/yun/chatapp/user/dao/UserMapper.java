package com.yun.chatapp.user.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yun.chatapp.user.model.User;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface UserMapper extends BaseMapper<User> {
}