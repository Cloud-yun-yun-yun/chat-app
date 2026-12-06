package com.yun.chatapp.websocket.feign;

import com.yun.chatapp.common.model.Result;
import java.util.List;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * 群服务 Feign 客户端：消费端推送前需要查询群成员 id 列表。
 * group-service 提供内部免鉴权接口 /api/group/internal/{groupId}/member-ids，
 * 仅在服务间调用，网关不路由该路径。
 */
@FeignClient(name = "group-service")
public interface GroupServiceClient {

    /** 查询群内所有成员 id（供推送分发使用） */
    @GetMapping("/api/group/internal/{groupId}/member-ids")
    Result<List<Long>> listMemberIds(@PathVariable("groupId") Long groupId);
}