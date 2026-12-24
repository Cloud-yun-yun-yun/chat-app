# ChatApp 聊天应用

基于 Spring Boot 的即时聊天应用，包含**单体版**（本仓库 `chat-server`）与**微服务版**（独立工程 `../chat-app-ms`）两套后端实现，前端使用 React 19 + TypeScript，支持私聊、群聊、文件上传、短信登录等核心功能。

## 技术栈

- Java 17 + Spring Boot 3.5+ / Spring Cloud 2025
- 微服务组件：Nacos（注册发现）、Spring Cloud Gateway（网关）、OpenFeign + LoadBalancer、Netty WebSocket、RabbitMQ（消息推送）、Redis（缓存/分布式锁 Redisson）
- 持久化：PostgreSQL + MyBatis-Plus
- 对象存储：MinIO（兼容 S3 API）
- 前端：React 19 + TypeScript + Vite（`chat-web` 目录）
- 消息内容通过敏感词过滤处理

## 项目结构

```
chat-app/
├── chat-server/              # 单体版后端（旧版，功能完整）
├── netty-server/             # 独立 WebSocket 推送服务（WS 8878）：只依赖 MQ + Redis，两套后端共用
└── chat-web/                 # 前端（React 19 + TypeScript + Vite）
```

微服务版后端已拆分为**同级独立工程** `../chat-app-ms`（多模块聚合工程），单独构建、单独启动：

```
chat-app-ms/
├── common/                   # 公共模块：统一返回、异常、拦截器、消息契约等
├── gateway-service/          # 网关（8090）：统一外部入口，按路径路由
├── user-service/             # 用户服务（8095）：登录、用户资料、跨服务用户信息
├── relation-service/         # 关系服务（8091）：好友、好友申请、私聊消息
├── file-service/             # 文件服务（8093）：MinIO 上传/回显
└── group-service/            # 群聊服务（8094）：群信息、成员、群消息
```

两个工程之间没有代码依赖，仅通过 RabbitMQ / Redis / PostgreSQL 这些本地中间件解耦：`netty-server` 自带两套消息契约包副本（单体版 `modules.*.model` 与微服务版 `common.model`），同时兼容两套后端，故 `chat-app` 里跑 `netty-server`、`chat-app-ms` 里跑微服务，互不影响。

## 核心链路（异步实时消息推送 / 已读未读）

- **建连**：前端携带 token 连接 `ws://<gateway域名>:8878/ws/chat?token=xxx`，netty-server 通过 Redis 登录态校验后建立连接，并把 `userId → Channel` 注册到内存映射，重复登录时新连接顶掉旧连接。
- **发送（写链路）**：发送方经网关走 HTTP 接口上报消息到 relation-service / group-service；服务端以「会话 / 群」为粒度上 Redisson 分布式锁，配合 Redis 原子自增序列号完成「生成 seq + 幂等校验 + 落库」，保证同会话消息有序不重；落库成功即发布 RabbitMQ。
- **推送（读链路）**：netty-server 订阅队列，由 Netty 直接推送给在线接收方（群聊广播给除发送者外的其他成员）、发送方则前端本地乐观更新，刷新页面时按历史消息接口回捞；MQ 与 WS 解耦，落库即算送达（DELIVERED），推送过程完全异步，不阻塞发送请求。
- **已读未读**：私聊收到消息后前端调标记已读接口，服务端把「对方发来且 seq ≤ lastId」的消息置为 READED 并发布已读事件，WS 把 READ 回执推给对方，对方实时将自己发出的消息标为已读；群聊用 Redis 哈希 `chat:read:group:{groupId}` 记录每个成员已读到的最新消息 id，标记已读时更新游标并广播已读事件，其他成员据此实时刷新最后一条消息的已读人数。

## 数据库

微服务版**暂不分库**，各服务仍连接原有数据库 `chat_app`，表按服务边界划分：

| 服务 | 数据表 |
|------|--------|
| user-service | `app_user` |
| relation-service | `friend`、`friend_request`、`private_message` |
| group-service | `group_info`、`group_member`、`group_message` |

建表脚本位于 `chat-server/src/main/resources/sql/`（`app_user.sql`、`private_chat.sql`、`group.sql`）。

## 外部依赖

| 组件 | 地址 |
|------|------|
| PostgreSQL | `localhost:5433/chat_app`（postgres / 123456） |
| Redis | `localhost:6380` |
| RabbitMQ | `localhost:5672`，vhost `/chat`（chat_app / 123456） |
| MinIO | `http://localhost:9000` |
| Nacos | `localhost:8848` |

## 启动方式

微服务版在独立工程 `chat-app-ms` 中启动，本仓库负责单体版、推送服务与前端：

1. 启动上述外部依赖（数据库、Redis、RabbitMQ、MinIO、Nacos）。
2. 执行建表脚本初始化数据库。
3. **微服务版**：在 `chat-app-ms` 下执行 `mvn install` 构建公共模块，再依次启动 `gateway-service`、`user-service`、`relation-service`、`group-service`、`file-service`。
4. **推送服务**：启动 `chat-app/netty-server`（WebSocket 8878，与第 3 步跨工程运行也无需任何改动）。
5. **前端**：在 `chat-web` 下执行 `npm install`，再执行 `npm run dev`（默认 Vite 开发地址 `http://localhost:5173`）。

单体版如需直接运行，启动 `chat-server` 即可（默认 `external` 模式不消费 MQ，推送仍由 `netty-server` 负责）。

网关为统一入口：`http://localhost:8090`，支持跨域，按前缀路由到各服务。