package com.yun.chatapp.relation.config;

import feign.RequestInterceptor;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ServerWebExchange;

/**
 * Feign 透传 Authorization：本服务作为调用方时，把当前请求的登录凭证转发给下游服务，
 * 下游服务（如 user-service）可独立完成鉴权并还原 userId。
 * 仅在存在当前请求上下文时透传；无人调用上下文（如定时任务）则不附加。
 */
@Configuration
public class FeignAuthForwardConfig {

    @Bean
    public RequestInterceptor forwardAuthorization() {
        return requestTemplate -> {
            ServletRequestAttributes attributes =
                    (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attributes != null) {
                HttpServletRequest request = attributes.getRequest();
                String token = request.getHeader("Authorization");
                if (token != null) {
                    requestTemplate.header("Authorization", token);
                }
            }
        };
    }
}