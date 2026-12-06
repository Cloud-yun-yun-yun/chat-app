package com.yun.chatapp.relation;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * 关系服务启动类：
 * - 扫描 com.yun.chatapp 全量包，复用 common 的鉴权拦截器 / 全局异常处理 / ThreadLocal 上下文
 * - 服务发现注册到 Nacos，供网关与其它服务通过 lb:// 调用
 */
@SpringBootApplication(scanBasePackages = "com.yun.chatapp")
@EnableDiscoveryClient
@EnableFeignClients(basePackages = "com.yun.chatapp.relation.feign")
public class RelationApplication {

    public static void main(String[] args) {
        SpringApplication.run(RelationApplication.class, args);
    }
}