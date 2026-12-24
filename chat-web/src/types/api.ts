/**
 * API 类型定义（与后端 Java VO / 实体 / DTO 一一对应）
 * 后端 LocalDateTime 序列化为 ISO 字符串，Long 序列化为 number。
 * request 拦截器已对 Result<T> 解包，API 函数返回的泛型直接是 T。
 */

// ========== 通用 ==========

/** 后端统一响应体 Result<T>；正常调用 request 拿到的是 data，即 T */
export interface ApiResult<T> {
  code: number
  msg: string
  data: T
}

/** 消息类型：PrivateMessage / GroupMessage */
export type MessageType = 'TEXT' | 'AUDIO' | 'IMAGE' | 'FILE'

/** 私聊消息送达状态：PENDING=处理中 DELIVERED=已送达 READED=已读 */
export type MessageStatus = 'PENDING' | 'DELIVERED' | 'READED'

/** 好友申请状态：0=待处理 1=已同意 2=已拒绝 */
export type FriendRequestStatus = 0 | 1 | 2

/** 好友申请方向：IN=我收到 OUT=我发出 */
export type FriendRequestDirection = 'IN' | 'OUT'

/** 通用消息发送入参（/api/friend/send、/api/group/send 共用的 content/附件字段） */
export interface SendMessagePayload {
  content?: string
  msgType?: MessageType | string
  audio?: string
  audioDuration?: number
  image?: string
  fileName?: string
  file?: string
  fileSize?: number
}

/** 后端 common/model/Message：发送消息接口的完整请求体 */
export interface SendMessageRequest extends SendMessagePayload {
  type?: string
  chatType?: string
  senderId?: number
  groupId?: number
  toUserId?: number
  data?: unknown
}

// ========== 用户模块 ==========

/** user/model/User */
export interface User {
  id: number
  phone: string
  nickname: string
  avatar: string | null
  createTime: string | null
}

/** user/model/UserBriefVO */
export interface UserBriefVO {
  id: number
  nickname: string
  avatar: string | null
}

/** user/model/SmsCodeDTO */
export interface SmsCodePayload {
  phone: string
}

/** user/model/SmsLoginDTO */
export interface SmsLoginPayload {
  phone: string
  code: string
}

/** user/model/LogoutDTO */
export interface LogoutPayload {
  token: string
}

/** user/model/UpdateUserDTO */
export interface UpdateUserPayload {
  avatar?: string
  nickname?: string
  phone?: string
}

// ========== 好友模块 ==========

/** friend/model/FriendVO */
export interface FriendVO {
  friendId: number
  nickname: string
  avatar: string | null
  lastMessage: string | null
  lastMessageType: MessageType | string | null
  lastMessageTime: string | null
  lastMessageId: number | null
  lastMessageStatus: MessageStatus | string | null
  unreadCount: number
}

/** friend/model/FriendSearchVO */
export interface FriendSearchVO {
  userId: number
  nickname: string
  avatar: string | null
  isSelf: boolean
  isFriend: boolean
  requestSent: boolean
}

/** friend/model/FriendRequestVO */
export interface FriendRequestVO {
  requestId: number
  direction: FriendRequestDirection | string
  fromUserId: number
  fromName: string
  fromAvatar: string | null
  toUserId: number
  toName: string
  toAvatar: string | null
  message: string | null
  status: FriendRequestStatus
  /** 接收者是否已读：0=未读 1=已读（仅 direction=IN 有效） */
  toUserRead: number
  createTime: string | null
}

/** friend/model/PrivateMessage */
export interface PrivateMessage {
  id: number
  fromUserId: number
  fromName: string
  toUserId: number
  content: string | null
  msgType: MessageType | string
  audio: string | null
  audioDuration: number | null
  image: string | null
  fileName: string | null
  file: string | null
  fileSize: number | null
  status: MessageStatus | string
  /** 会话关系键：LEAST(a,b):GREATEST(a,b) */
  relationKey: string | null
  seqNo: number | null
  createTime: string | null
}

/** friend/model/SendFriendRequestDTO */
export interface SendFriendRequestPayload {
  phone: string
  message?: string
}

/** friend/model/HandleFriendRequestDTO */
export interface HandleFriendRequestPayload {
  requestId: number
  accept: boolean
}

/** 发送私聊消息入参 */
export interface SendPrivateMessagePayload extends SendMessagePayload {
  toUserId: number
}

/** friend/model/MessageReadEvent（MQ / WS 已读事件，预留） */
export interface MessageReadEvent {
  fromUserId: number
  toUserId: number
  relationKey: string
  readTime: string
  lastMsgId: number | null
}

// ========== 群组模块 ==========

/** group/model/GroupInfo */
export interface GroupInfo {
  id: number
  groupName: string
  groupOwner: number
  inviteCode: string
  createTime: string | null
}

/** group/model/GroupInfoVO */
export interface GroupInfoVO {
  id: number
  groupName: string
  groupOwner: number
  inviteCode: string
  createTime: string | null
  lastMessage: string | null
  lastMessageType: MessageType | string | null
  lastMessageTime: string | null
  unreadCount: number
}

/** group/model/GroupMemberVO */
export interface GroupMemberVO {
  userId: number
  nickname: string
  groupNickname: string
  avatar: string | null
  owner: boolean
  me: boolean
}

/** group/model/GroupDetailVO */
export interface GroupDetailVO {
  id: number
  groupName: string
  groupOwner: number
  inviteCode: string
  createTime: string | null
  myUserId: number
  myNickname: string
  myGroupNickname: string
  members: GroupMemberVO[]
}

/** group/model/GroupMessage */
export interface GroupMessage {
  id: number
  groupId: number
  senderId: number
  senderName: string
  content: string | null
  msgType: MessageType | string
  audio: string | null
  audioDuration: number | null
  image: string | null
  fileName: string | null
  file: string | null
  fileSize: number | null
  seqNo: number | null
  readCount: number
  createTime: string | null
}

/** group/model/GroupReadCountVO */
export interface GroupReadCountVO {
  messageId: number
  readCount: number
}

/** 发送群聊消息入参 */
export interface SendGroupMessagePayload extends SendMessagePayload {
  groupId: number
}

/** group/model/GroupInfoDTO */
export interface GroupInfoPayload {
  groupName: string
}

/** group/model/GroupJoinDTO */
export interface GroupJoinPayload {
  inviteCode: string
}

/** group/model/UpdateGroupNicknameDTO */
export interface UpdateGroupNicknamePayload {
  groupId: number
  groupNickname: string
}

/** group/model/GroupMessageDTO（MQ 推送 / WS 下发载荷） */
export interface GroupMessageDTO {
  type: 'CHAT' | 'READ' | string
  receiverIds: number[]
  id: number | null
  groupId: number
  senderId: number | null
  senderName: string | null
  content: string | null
  msgType: MessageType | string | null
  audio: string | null
  audioDuration: number | null
  image: string | null
  fileName: string | null
  file: string | null
  fileSize: number | null
  seqNo: number | null
  readCount: number | null
  createTime: string | null
  /** 群已读事件字段 */
  lastMsgId: number | null
  readTime: string | null
}

// ========== 对象存储模块 ==========

/** objectStorge/model/UploadVO */
export interface UploadVO {
  key: string
  url: string
}

// ========== 前端兼容类型 ==========

/**
 * 会话列表统一类型：群聊(GroupInfoVO) 与好友私聊(FriendVO) 字段名不一致，
 * 按 app 端 frontend/src/utils/message.js 的映射规则归一后供页面消费：
 * - 群聊：id=GroupInfoVO.id，nickname=groupName，avatar 兼容为空串，无 lastMsgStatus
 * - 好友：id=FriendVO.friendId，nickname=nickname，avatar=avatar，lastMsgStatus=lastMessageStatus
 * - 两者共用 lastMessage / lastMessageTime / unreadCount，排序按 lastMessageTime 时间戳
 */
export interface ConversationItem {
  /** 会话 id：群聊取 GroupInfoVO.id，好友取 FriendVO.friendId */
  id: number
  /** 会话类型：GROUP=群聊，USER=好友私聊（同一 id 可能重复，需配合 type 区分） */
  type: 'GROUP' | 'USER'
  /** 显示名称：群聊取 groupName，好友取 nickname */
  nickname: string
  /** 头像：群聊无头像字段，兼容为空串；好友取 avatar */
  avatar: string
  /** 最后一条消息预览，后端 content 已统一为占位文案 */
  lastMessage: string
  /** 格式化后的时间文案：今天 HH:mm / 昨天 / M月D日 / 年/月/日 */
  time: string
  /** 排序用时间戳（毫秒） */
  sort: number
  /** 未读消息数 */
  unread: number
  /** 仅私聊会话有：最后一条我发出的消息送达状态 */
  lastMsgStatus?: MessageStatus | string | null
}
