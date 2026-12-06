package com.yun.chatapp.group.feign;

import com.yun.chatapp.common.model.Result;
import com.yun.chatapp.group.model.UserBriefVO;
import java.util.List;
import java.util.Map;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * 用户服务 Feign 客户端：user-service 为 app_user 的唯一数据源，
 * 建群 / 入群 / 群详情 / 群消息时按需拉取昵称头像。
 */
@FeignClient(name = "user-service")
public interface UserServiceClient {

    /** 批量查询用户简要信息：入参 userId 列表，返回 id->简要信息 映射（未命中用户不包含） */
    @PostMapping("/api/user/briefs")
    Result<Map<Long, UserBriefVO>> listBriefByUserIds(@RequestBody List<Long> userIds);
}