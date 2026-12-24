# ChatApp 聊天应用

基于 **Spring Boot + React** 的即时聊天应用：手机号验证码登录，支持私聊、群聊与文本 / 语音 / 图片 / 文件消息，消息经 WebSocket 实时推送并带已读回执。

## 界面预览

**登录 / 注册**：手机号 + 短信验证码，登录即注册。

![登录页](img/login.png)

**会话列表**：私聊与群聊混排，展示最后一条消息、时间与未读红点；左侧导航可切换消息、好友与设置。

![会话列表](img/message.png)

**聊天窗口**：文本 / 语音 / 图片 / 文件消息，右侧为自己的消息，并显示对方或群成员是否已读。

![聊天界面](img/view.png)

## 技术栈

| 层次 | 选型 |
|------|------|
| 后端 | Java 17 + Spring Boot 3.5 |
| 持久化 | PostgreSQL + MyBatis-Plus |
| 缓存 / 分布式锁 | Redis + Redisson |
| 消息推送 | RabbitMQ + Netty WebSocket |
| 对象存储 | MinIO（兼容 S3 API） |
| 前端 | React 19 + TypeScript + Vite |
| 内容安全 | 敏感词过滤 |

## 项目结构

```
chat-app/
├── chat-server/              # 后端服务（HTTP 接口 + 业务逻辑 + 消息落库）
├── netty-server/             # 独立 WebSocket 推送服务（8878）：只依赖 MQ + Redis
└── chat-web/                 # 前端（React 19 + TypeScript + Vite）
```

## 核心链路（异步实时消息推送 / 已读未读）

- **建连**：前端携带 token 连接 `ws://<host>:8878/ws/chat?token=xxx`，netty-server 通过 Redis 校验登录态后建立连接，并把 `userId → Channel` 注册到内存映射，重复登录时新连接顶掉旧连接。
- **发送（写链路）**：前端经 HTTP 把消息提交给 chat-server；服务端以「会话 / 群」为粒度上 Redisson 分布式锁，配合 Redis 原子自增序列号完成「生成 seq + 幂等校验 + 落库」，保证同会话消息有序不重；落库成功即发布 RabbitMQ。
- **推送（读链路）**：netty-server 订阅队列，由 Netty 直接推送给在线接收方（群聊广播给除发送者外的其他成员），发送方前端本地乐观更新、刷新页面时按历史消息接口回捞；MQ 与 WS 解耦，落库即算送达，推送完全异步，不阻塞发送请求。
- **已读未读**：私聊收到消息后前端调标记已读接口，服务端把「对方发来且 seq ≤ lastId」的消息置为 READED 并发布已读事件，WS 把 READ 回执推给对方，对方实时将自己发出的消息标为已读；群聊用 Redis 哈希 `chat:read:group:{groupId}` 记录每个成员已读到的最新消息 id，标记已读时更新游标并广播已读事件，其他成员据此实时刷新最后一条消息的已读人数。

## 数据库

统一使用数据库 `chat_app`，建表脚本位于 `chat-server/src/main/resources/sql/`（`app_user.sql`、`private_chat.sql`、`group.sql`；存量库升级见 `upgrade_media_fields.sql`）。

| 表 | 说明 |
|------|------|
| `app_user` | 用户与登录态 |
| `friend`、`friend_request` | 好友关系、好友申请 |
| `private_message` | 私聊消息 |
| `group_info`、`group_member` | 群信息、群成员 |
| `group_message` | 群聊消息 |

消息类型字段 `msg_type` 取值：`TEXT` 文本、`AUDIO` 语音、`IMAGE` 图片、`FILE` 文件，图片与文件存对象存储 key，经 `/files/{key}` 回显。

## 外部依赖

| 组件 | 地址 |
|------|------|
| PostgreSQL | `localhost:5433/chat_app`（postgres / 123456） |
| Redis | `localhost:6380` |
| RabbitMQ | `localhost:5672`，vhost `/chat`（chat_app / 123456） |
| MinIO | `http://localhost:9000` |

## 启动方式

1. 启动上述外部依赖（数据库、Redis、RabbitMQ、MinIO）。
2. 执行 `chat-server/src/main/resources/sql/` 下的建表脚本初始化数据库。
3. 启动 `chat-server`（HTTP 8081，默认 `external` 模式：只生产 MQ，不做 WebSocket 推送）。
4. 启动 `netty-server`（WebSocket 8878：独占消费 MQ，推送给在线用户）。
5. 启动前端：在 `chat-web` 下执行 `npm install`，再执行 `npm run dev`（默认 Vite 开发地址 `http://localhost:5173`）。

前端开发代理默认指向 `http://localhost:8081`（见 `chat-web/vite.config.ts`），WebSocket 直连本机 `8878`。