package com.yun.chatapp.modules.group.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yun.chatapp.modules.group.model.GroupInfo;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface GroupInfoMapper extends BaseMapper<GroupInfo> {
}