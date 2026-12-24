import { request } from '@/utils/request'
import type {
  FriendRequestVO,
  FriendSearchVO,
  FriendVO,
  HandleFriendRequestPayload,
  PrivateMessage,
  SendFriendRequestPayload,
  SendPrivateMessagePayload,
} from '@/types/api'

// ========== 好友模块 ==========

// 我的好友列表
export const listFriends = () => request<FriendVO[]>({ url: '/api/friend/list' })

// 按手机号搜索用户，判断是否好友/是否已申请
export const searchFriend = (phone: string) =>
  request<FriendSearchVO>({ url: '/api/friend/search', params: { phone } })

// 发送好友申请：{ phone, message }
export const sendFriendRequest = (data: SendFriendRequestPayload) =>
  request<string>({ url: '/api/friend/request', method: 'POST', data })

// 我收到的好友申请列表
export const listFriendRequests = () =>
  request<FriendRequestVO[]>({ url: '/api/friend/request/list' })

// 接收方标记收到的申请为已读：进入申请列表页时调用
export const markFriendRequestsRead = () =>
  request<string>({ url: '/api/friend/request/read', method: 'PUT' })

// 处理好友申请：{ requestId, accept }
export const handleFriendRequest = (data: HandleFriendRequestPayload) =>
  request<string>({ url: '/api/friend/request/handle', method: 'POST', data })

// 删除好友
export const removeFriend = (friendId: number) =>
  request<string>({ url: `/api/friend/${friendId}`, method: 'DELETE' })

// 私聊历史消息
export const getPrivateMessages = (friendId: number) =>
  request<PrivateMessage[]>({ url: `/api/friend/${friendId}/messages` })

// 标记与好友的私聊已读：lastId 为已读游标，服务端把 id <= lastId 的好友消息置为已读
export const markPrivateMessagesRead = (friendId: number, lastId?: number | null) =>
  request<string>({
    url: `/api/friend/${friendId}/read`,
    method: 'PUT',
    params: lastId == null ? undefined : { lastId },
  })

// 发送私聊消息：HTTP 入队，由 MQ 消费者推送给收发双方。
// 图片/文件消息各自携带对应字段：IMAGE 传 image；FILE 传 file + fileName + fileSize
export const sendPrivateMessage = (payload: SendPrivateMessagePayload) =>
  request<PrivateMessage>({ url: '/api/friend/send', method: 'POST', data: payload })
