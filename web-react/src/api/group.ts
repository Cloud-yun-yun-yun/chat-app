import { request } from '@/utils/request'
import type {
  GroupDetailVO,
  GroupInfoVO,
  GroupMessage,
  GroupReadCountVO,
  SendGroupMessagePayload,
} from '@/types/api'

// ========== 群组模块 ==========

// 创建群聊，返回群信息
export const createGroup = (groupName: string) =>
  request<GroupInfoVO>({ url: '/api/group/create', method: 'POST', data: { groupName } })

// 通过邀请码加入群聊
export const joinGroup = (inviteCode: string) =>
  request<string>({ url: '/api/group/join', method: 'POST', data: { inviteCode } })

// 退出群聊
export const quitGroup = (groupId: number) =>
  request<string>({ url: `/api/group/quit/${groupId}`, method: 'POST' })

// 解散群聊
export const deleteGroup = (groupId: number) =>
  request<string>({ url: `/api/group/delete/${groupId}`, method: 'POST' })

// 我的群列表
export const getMyGroups = () => request<GroupInfoVO[]>({ url: '/api/group/my' })

// 群聊历史消息
export const getGroupMessages = (groupId: number) =>
  request<GroupMessage[]>({ url: `/api/group/${groupId}/messages` })

// 发送群聊消息：HTTP 入队，由 MQ 消费者推送给除发送者外的群成员。
// 图片/文件消息各自携带对应字段：IMAGE 传 image；FILE 传 file + fileName + fileSize
export const sendGroupMessage = (payload: SendGroupMessagePayload) =>
  request<GroupMessage>({ url: '/api/group/send', method: 'POST', data: payload })

// 标记群消息已读：lastMessageId 为已读游标，进入群聊页 / 收到新消息时调用
export const markGroupMessagesRead = (groupId: number, lastMessageId?: number | null) =>
  request<string>({
    url: `/api/group/${groupId}/read`,
    method: 'POST',
    params: lastMessageId == null ? undefined : { lastMessageId },
  })

// 查询群消息已读人数（权威）：返回 GroupReadCountVO
export const getGroupReadCount = (groupId: number, lastMessageId?: number | null) =>
  request<GroupReadCountVO>({
    url: `/api/group/${groupId}/read-count`,
    params: lastMessageId == null ? undefined : { lastMessageId },
  })

// 群聊详情（成员列表 / 邀请码 / 我的昵称）
export const getGroupDetail = (groupId: number) =>
  request<GroupDetailVO>({ url: `/api/group/${groupId}/detail` })

// 修改我的群昵称：{ groupId, groupNickname }
export const updateGroupNickname = (groupId: number, groupNickname: string) =>
  request<string>({
    url: '/api/group/member/nickname',
    method: 'POST',
    data: { groupId, groupNickname },
  })
