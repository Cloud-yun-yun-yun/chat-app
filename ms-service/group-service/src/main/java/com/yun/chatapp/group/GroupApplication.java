package com.yun.chatapp.group;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * 群聊服务启动类：
 * - 扫描 com.yun.chatapp 全量包，复用 common 的鉴权拦截器 / 全局异常处理 / ThreadLocal 上下文 / RabbitMQ 公共配置
 * - 服务发现注册到 Nacos，供网关与其它服务通过 lb:// 调用
 * - 用户昵称/头像等 app_user 明细以 user-service 为唯一数据源，经 Feign 拉取
 */
@SpringBootApplication(scanBasePackages = "com.yun.chatapp")
@EnableDiscoveryClient
@EnableFeignClients(basePackages = "com.yun.chatapp.group.feign")
public class GroupApplication {

    public static void main(String[] args) {
        SpringApplication.run(GroupApplication.class, args);
    }
}