package com.yun.collab.modules.group.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yun.collab.modules.group.model.GroupMember;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface GroupMemberMapper extends BaseMapper<GroupMember> {
}