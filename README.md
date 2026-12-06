# ChatApp 聊天应用

基于 Spring Boot 的即时聊天应用，同时提供**单体版**与**微服务版**两套后端实现，支持私聊、群聊、文件上传、短信登录等核心功能。

## 技术栈

- Java 17 + Spring Boot 3.5+ / Spring Cloud 2025
- 微服务组件：Nacos（注册发现）、Spring Cloud Gateway（网关）、OpenFeign + LoadBalancer、Netty WebSocket、RabbitMQ（消息推送）、Redis（缓存/分布式锁 Redisson）
- 持久化：PostgreSQL + MyBatis-Plus
- 对象存储：MinIO（兼容 S3 API）
- 消息内容通过敏感词过滤处理

## 项目结构

```
chat-app/
├── backend/                  # 单体版后端（旧版，功能完整）
└── ms-service/               # 微服务版后端（多模块聚合工程）
    ├── common/               # 公共模块：统一返回、异常、拦截器、消息契约等
    ├── gateway-service/      # 网关（8090）：统一外部入口，按路径路由
    ├── user-service/         # 用户服务（8081）：登录、用户资料、跨服务用户信息
    ├── relation-service/     # 关系服务（8091）：好友、好友申请、私聊消息
    ├── websocket-service/    # WebSocket 服务（8092 / WS 8878）：Netty 消息推送
    ├── file-service/         # 文件服务（8093）：MinIO 上传/回显
    └── group-service/        # 群聊服务（8094）：群信息、成员、群消息
```

## 数据库

微服务版**暂不分库**，各服务仍连接原有数据库 `chat_app`，表按服务边界划分：

| 服务 | 数据表 |
|------|--------|
| user-service | `app_user` |
| relation-service | `friend`、`friend_request`、`private_message` |
| group-service | `group_info`、`group_member`、`group_message` |

建表脚本位于 `backend/src/main/resources/sql/`（`app_user.sql`、`private_chat.sql`、`group.sql`）。

## 外部依赖

| 组件 | 地址 |
|------|------|
| PostgreSQL | `localhost:5433/chat_app`（postgres / 123456） |
| Redis | `localhost:6380` |
| RabbitMQ | `localhost:5672`，vhost `/chat`（chat_app / 123456） |
| MinIO | `http://localhost:9000` |
| Nacos | `localhost:8848` |

## 启动方式

1. 启动上述外部依赖（数据库、Redis、RabbitMQ、MinIO、Nacos）。
2. 执行建表脚本初始化数据库。
3. 在 `ms-service` 下执行 `mvn install` 构建公共模块。
4. 依次启动 `gateway-service`、`user-service`、`relation-service`、`group-service`、`file-service`、`websocket-service`。

网关为统一入口：`http://localhost:8090`，支持跨域，按前缀路由到各服务。