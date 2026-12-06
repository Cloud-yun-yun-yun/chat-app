package com.yun.chatapp.websocket;

import com.yun.chatapp.common.config.RabbitMQConfig;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Import;

/**
 * WebSocket 推送服务启动类：
 * 纯 Netty 长连接服务，消费 RabbitMQ 消息并推送给在线用户；
 * 经 Feign 调用 group-service 内部接口获取群成员列表以完成推送分发。
 */
@SpringBootApplication
@EnableDiscoveryClient
@EnableFeignClients(basePackages = "com.yun.chatapp.websocket.feign")
@Import(RabbitMQConfig.class)
public class WebsocketApplication {

    public static void main(String[] args) {
        SpringApplication.run(WebsocketApplication.class, args);
    }
}