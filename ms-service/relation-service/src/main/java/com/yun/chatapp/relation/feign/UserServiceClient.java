package com.yun.chatapp.relation.feign;

import com.yun.chatapp.common.model.Result;
import com.yun.chatapp.relation.model.UserBriefVO;
import java.util.List;
import java.util.Map;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 用户服务 Feign 客户端：user-service 为 app_user 的唯一数据源，
 * 好友列表 / 好友申请 list / 私聊发送时按需拉取昵称头像。
 */
@FeignClient(name = "user-service")
public interface UserServiceClient {

    /** 批量查询用户简要信息：入参 userId 列表，返回 id->简要信息 映射（未命中用户不包含） */
    @PostMapping("/api/user/briefs")
    Result<Map<Long, UserBriefVO>> listBriefByUserIds(@RequestBody List<Long> userIds);

    /** 内部接口：按手机号精确查询用户简要信息，供好友搜索、发送好友申请使用（需透传 Authorization 鉴权） */
    @GetMapping("/api/internal/user/by-phone")
    Result<UserBriefVO> getBriefByPhone(@RequestParam("phone") String phone);
}