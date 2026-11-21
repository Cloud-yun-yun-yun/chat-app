package com.yun.collab.modules.group.service;

import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.yun.collab.modules.group.dao.GroupInfoMapper;
import com.yun.collab.modules.group.model.GroupInfo;
import org.springframework.stereotype.Service;

@Service
public class GroupService extends ServiceImpl<GroupInfoMapper, GroupInfo> {
}