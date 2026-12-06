package com.yun.chatapp.group.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yun.chatapp.common.model.GroupMessage;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface GroupMessageMapper extends BaseMapper<GroupMessage> {
}