package com.yun.chatapp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 独立 WebSocket 推送服务启动类。
 *
 * 职责单一：维持与前端的 Netty 长连接（在线表）、消费 RabbitMQ 消息、按在线表推送。
 * 不依赖任何业务服务，不查库、不 Feign；接收者由业务服务查库算好随消息带来。
 * 同时兼容单机版（com.yun.chatapp.modules.*.model）与微服务版（com.yun.chatapp.common.model）
 * 两套契约包，靠 __TypeId__ 反序列化后按载荷类型分发到对应 handler。
 */
@SpringBootApplication
public class NettyApplication {

    public static void main(String[] args) {
        SpringApplication.run(NettyApplication.class, args);
    }
}
