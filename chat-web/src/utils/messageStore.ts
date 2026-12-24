import { useSyncExternalStore } from 'react'
import {
  getCurrentUser,
  getMyGroups,
  listFriendRequests,
  listFriends,
} from '@/api'
import type { ConversationItem, FriendVO } from '@/types/api'
import { formatTime, sortTime } from '@/utils/conversation'
import { getToken } from '@/utils/request'
import { onMessage } from '@/utils/ws'

/** 好友申请实时通知事件：联系人申请列表页订阅后刷新 */
export const FRIEND_REQUEST_NOTICE_EVENT = 'friendRequest:notice'

export interface MessageStoreState {
  /** 会话列表（群聊 + 好友私聊，按最后消息时间倒序） */
  conversations: ConversationItem[]
  /** 好友列表 */
  friends: FriendVO[]
  /** 当前登录用户 id */
  currentUserId: number | null
  /** 收到的待处理未读好友申请数 */
  friendRequestUnread: number
}

let state: MessageStoreState = {
  conversations: [],
  friends: [],
  currentUserId: null,
  friendRequestUnread: 0,
}

const listeners = new Set<() => void>()
let activeConversation: { type: 'GROUP' | 'USER'; id: number } | null = null
let subscribed = false

function setState(patch: Partial<MessageStoreState>) {
  state = { ...state, ...patch }
  listeners.forEach((fn) => fn())
}

export function getMessageStore(): MessageStoreState {
  return state
}

export function subscribeMessageStore(fn: () => void): () => void {
  listeners.add(fn)
  return () => listeners.delete(fn)
}

/** 组件中响应式读取全局会话/好友/未读状态 */
export function useMessageStore(): MessageStoreState {
  return useSyncExternalStore(subscribeMessageStore, getMessageStore)
}

export function getTotalUnread(): number {
  return state.conversations.reduce((sum, item) => sum + (item.unread || 0), 0)
}

/** 拉取全局会话列表、好友列表与当前用户（对齐 H5 utils/message.js 的 loadAll） */
export async function loadAll(): Promise<void> {
  if (!getToken()) {
    setState({ conversations: [], friends: [], currentUserId: null, friendRequestUnread: 0 })
    return
  }
  let meId: number | null = null
  try {
    const me = await getCurrentUser()
    meId = me?.id ?? null
  } catch {
    meId = null
  }
  const [groups, friends] = await Promise.all([
    getMyGroups().catch(() => []),
    listFriends().catch(() => []),
  ])

  const groupItems: ConversationItem[] = (groups || []).map((g) => ({
    id: g.id,
    type: 'GROUP',
    nickname: g.groupName,
    avatar: '',
    lastMessage: g.lastMessage || '',
    time: formatTime(g.lastMessageTime),
    sort: sortTime(g.lastMessageTime),
    unread: g.unreadCount || 0,
  }))
  const friendItems: ConversationItem[] = (friends || []).map((f) => ({
    id: f.friendId,
    type: 'USER',
    nickname: f.nickname,
    avatar: f.avatar || '',
    lastMessage: f.lastMessage || '',
    time: formatTime(f.lastMessageTime),
    sort: sortTime(f.lastMessageTime),
    unread: f.unreadCount || 0,
    lastMsgStatus: f.lastMessageStatus,
  }))
  const conversations = [...groupItems, ...friendItems].sort((a, b) => b.sort - a.sort)
  setState({
    conversations,
    friends: friends || [],
    currentUserId: meId,
  })
}

/** 从服务端同步好友申请未读数量（IN 且待处理且未读） */
export async function loadFriendRequestUnread(): Promise<void> {
  try {
    const list = (await listFriendRequests()) || []
    const count = list.filter(
      (r) => r.direction === 'IN' && r.status === 0 && r.toUserRead === 0,
    ).length
    setState({ friendRequestUnread: count })
  } catch {
    // 失败保留当前值
  }
}

function isActive(type: 'GROUP' | 'USER', id: number): boolean {
  return !!activeConversation && activeConversation.type === type && Number(activeConversation.id) === Number(id)
}

/** 进入本会话不累加未读；离开由聊天页卸载时调用 */
export function enterConversation(type: 'GROUP' | 'USER', id: number) {
  activeConversation = { type, id: Number(id) }
}

export function leaveConversation() {
  activeConversation = null
}

/** 点击会话即本地清零未读（服务端已读游标由聊天页负责） */
export function markConversationRead(type: 'GROUP' | 'USER', id: number) {
  const conversations = state.conversations.map((item) =>
    item.type === type && Number(item.id) === Number(id) ? { ...item, unread: 0 } : item,
  )
  setState({ conversations })
}

const applyRealtimeGroup = async (groupId: number, data: any) => {
  const index = state.conversations.findIndex(
    (item) => item.type === 'GROUP' && Number(item.id) === groupId,
  )
  if (index === -1) {
    await loadAll()
    return
  }
  const old = state.conversations[index]
  const conversations = state.conversations.filter((_, i) => i !== index)
  conversations.unshift({
    ...old,
    lastMessage: data.content || '',
    time: formatTime(data.createTime),
    sort: sortTime(data.createTime),
    unread: isActive('GROUP', groupId) || Number(data.senderId) === state.currentUserId
      ? (old.unread || 0)
      : (old.unread || 0) + 1,
  })
  setState({ conversations })
}

const applyRealtimeUser = async (data: any) => {
  if (state.currentUserId == null) return
  const fromId = Number(data.fromUserId)
  const friendId = fromId === state.currentUserId ? Number(data.toUserId) : fromId
  const index = state.conversations.findIndex(
    (item) => item.type === 'USER' && Number(item.id) === friendId,
  )
  if (index === -1) {
    await loadAll()
    return
  }
  const old = state.conversations[index]
  const conversations = state.conversations.filter((_, i) => i !== index)
  conversations.unshift({
    ...old,
    lastMessage: data.content || '',
    time: formatTime(data.createTime),
    sort: sortTime(data.createTime),
    lastMsgStatus: fromId === state.currentUserId ? data.status : null,
    unread: fromId === state.currentUserId || isActive('USER', friendId)
      ? (old.unread || 0)
      : (old.unread || 0) + 1,
  })
  setState({ conversations })
}

const applyReadReceipt = (raw: any) => {
  if (state.currentUserId == null || raw.chatType !== 'USER' || !raw.data) return
  const data = raw.data
  if (Number(data.toUserId) !== state.currentUserId) return
  const friendId = Number(data.fromUserId) === state.currentUserId
    ? Number(data.toUserId)
    : Number(data.fromUserId)
  const conversations = state.conversations.map((item) =>
    item.type === 'USER' && Number(item.id) === friendId && item.lastMsgStatus != null
      ? { ...item, lastMsgStatus: 'READED' }
      : item,
  )
  setState({ conversations })
}

/** 全局唯一 WS 消息分发：只管未读红点与会话列表，具体消息渲染由聊天页内部订阅 */
export const dispatch = async (raw: any) => {
  if (!raw) return
  if (raw.type === 'READ') {
    applyReadReceipt(raw)
    return
  }
  if (raw.type === 'NOTICE') {
    setState({ friendRequestUnread: state.friendRequestUnread + 1 })
    window.dispatchEvent(new CustomEvent(FRIEND_REQUEST_NOTICE_EVENT, { detail: raw }))
    return
  }
  if (raw.type !== 'CHAT' || !raw.data) return
  const hasBody = raw.data.content != null || raw.data.image != null || raw.data.file != null
  if (!hasBody) return
  if (raw.chatType === 'GROUP' && raw.groupId != null) {
    await applyRealtimeGroup(Number(raw.groupId), raw.data)
  } else if (raw.chatType === 'USER') {
    await applyRealtimeUser(raw.data)
  }
}

/** 全局注册一次 WS 回调（与页面生命周期解耦） */
export function initMessageStore() {
  if (subscribed) return
  subscribed = true
  onMessage((msg) => {
    void dispatch(msg)
  })
}
