package com.yun.chatapp.relation.model;

import java.io.Serializable;
import lombok.Builder;

/**
 * 用户简要信息：作为 Feign 跨服务返回体，与 user-service 的 UserBriefVO 字段保持一致。
 * 关系服务不直接持有 app_user 表，User 明细以 user-service 为唯一数据源。
 */
@Builder
public record UserBriefVO(
        Long id,
        String nickname,
        String avatar) implements Serializable {
}