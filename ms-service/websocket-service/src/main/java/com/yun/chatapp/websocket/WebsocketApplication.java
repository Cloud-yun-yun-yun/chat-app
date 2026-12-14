package com.yun.chatapp.websocket;

import com.yun.chatapp.common.config.RabbitMQConfig;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.context.annotation.Import;

/**
 * WebSocket 推送服务启动类：
 * 纯 Netty 长连接服务，消费 RabbitMQ 消息并推送给在线用户；
 * 接收者由业务服务查库算好随消息带过来，本服务只跟本机内存在线表配对，不再经 Feign 反查群成员。
 */
@SpringBootApplication
@EnableDiscoveryClient
@Import(RabbitMQConfig.class)
public class WebsocketApplication {

    public static void main(String[] args) {
        SpringApplication.run(WebsocketApplication.class, args);
    }
}