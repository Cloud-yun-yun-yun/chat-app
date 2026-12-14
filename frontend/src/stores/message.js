import { ref, computed } from 'vue'
import { defineStore } from 'pinia'
import { getCurrentUser, getMyGroups, listFriends, listFriendRequests } from '../api/bussiness.js'
import { onMessage } from '../utils/ws.js'
import { playMsgTip } from '../utils/msgSound.js'

const pad = (n) => (n < 10 ? '0' + n : '' + n)

// 时间格式化：今天显示 时:分，昨天显示"昨天"，今年显示 M月D日，更早显示 年/月/日
const formatTime = (timeStr) => {
  if (!timeStr) return ''
  const date = new Date(timeStr)
  if (isNaN(date.getTime())) return ''
  const now = new Date()
  const startOfToday = new Date(now.getFullYear(), now.getMonth(), now.getDate())
  const startOfDate = new Date(date.getFullYear(), date.getMonth(), date.getDate())
  const diffDays = Math.round((startOfToday - startOfDate) / 86400000)
  if (diffDays <= 0) {
    return `${pad(date.getHours())}:${pad(date.getMinutes())}`
  }
  if (diffDays === 1) {
    return '昨天'
  }
  if (date.getFullYear() === now.getFullYear()) {
    return `${date.getMonth() + 1}月${date.getDate()}日`
  }
  return `${date.getFullYear()}年${date.getMonth() + 1}月${date.getDate()}日`
}

const sortTime = (timeStr) => {
  const t = new Date(timeStr).getTime()
  return isNaN(t) ? 0 : t
}

// 会话列表最后一条消息的预览文案：语音/图片/文件消息正文为空，统一显示固定占位；
// msgType 用于实时消息精确判断，time 用于会话列表接口（无 msgType）兜底判断"确实有消息"
const formatLastPreview = (content, time, msgType) => {
  if (msgType === 'AUDIO') return '[语音消息]'
  if (msgType === 'IMAGE') return '[图片]'
  if (msgType === 'FILE') return '[文件]'
  // 遗留数据无 msgType 的语音消息：正文为空且有时刻的兜底为语音
  if (!content && time) return '[语音消息]'
  return content || ''
}

// 全局消息状态层：会话列表（含未读数）+ 好友列表 + 底部 tabBar 角标
// WebSocket 消息在 store 实例化时注册的唯一全局回调中被消费，与页面生命周期解耦，
// 任意页面收到消息都会更新未读数与角标
export const useMessageStore = defineStore('message', () => {
  const conversations = ref([]) // [ { id, type: 'GROUP'|'USER', nickname, avatar, lastMessage, time, sort, unread, lastMsgStatus } ]
  const friends = ref([]) // [ { friendId, nickname, avatar } ]
  const currentUserId = ref(null)
  const activeConversation = ref(null) // { type: 'GROUP'|'USER', id } 当前打开的会话，用于实时消息不累加未读

  // 好友申请未读数：收到的待处理申请且未读的数量，驱动「新的朋友」入口与通讯录 tabBar 角标
  const friendRequestUnread = ref(0)

  const totalUnread = computed(() =>
      conversations.value.reduce((sum, item) => sum + (item.unread || 0), 0)
  )

  // 汇总未读数同步到底部 tabBar「消息」角标
  const syncTabBadge = () => {
    const total = totalUnread.value
    if (total > 0) {
      uni.setTabBarBadge({ index: 0, text: total > 99 ? '99+' : String(total) })
    } else {
      try { uni.removeTabBarBadge({ index: 0 }) } catch (e) { /* 无角标时忽略 */ }
    }
  }

  // 好友申请未读数同步到底部 tabBar「通讯录」角标
  const syncContactsBadge = () => {
    const total = friendRequestUnread.value
    if (total > 0) {
      uni.setTabBarBadge({ index: 1, text: total > 99 ? '99+' : String(total) })
    } else {
      try { uni.removeTabBarBadge({ index: 1 }) } catch (e) { /* 无角标时忽略 */ }
    }
  }

  // 从服务端拉取好友申请未读数（收到的待处理且未读 = toUserRead=0）
  const loadFriendRequestUnread = async () => {
    try {
      const list = (await listFriendRequests()) || []
      friendRequestUnread.value = list.filter(
          (r) => r.direction === 'IN' && r.status === 0 && r.toUserRead === 0
      ).length
    } catch (e) {
      // 请求失败保留当前值，下次再同步
    }
    syncContactsBadge()
  }

  // 拉取会话列表：群聊会话 + 好友私聊会话混合，按最后消息时间倒序
  const loadAll = async () => {
    const token = uni.getStorageSync('token')
    if (!token) {
      conversations.value = []
      friends.value = []
      return
    }
    try {
      const user = await getCurrentUser()
      currentUserId.value = user ? user.id : null
    } catch (e) {
      currentUserId.value = null
    }
    const groups = await getMyGroups().catch(() => [])
    const friendList = await listFriends().catch(() => [])

    const chatList = (groups || []).map((g) => ({
      type: 'GROUP',
      id: g.id,
      nickname: g.groupName,
      avatar: g.avatar || '',
      lastMessage: formatLastPreview(g.lastMessage, g.lastMessageTime, g.lastMessageType),
      time: formatTime(g.lastMessageTime),
      sort: sortTime(g.lastMessageTime),
      unread: g.unreadCount || 0,
    }))
    chatList.push(...(friendList || []).map((f) => ({
      type: 'USER',
      id: f.friendId,
      nickname: f.nickname,
      avatar: f.avatar || '',
      lastMessage: formatLastPreview(f.lastMessage, f.lastMessageTime, f.lastMessageType),
      time: formatTime(f.lastMessageTime),
      sort: sortTime(f.lastMessageTime),
      lastMsgStatus: f.lastMessageStatus,
      unread: f.unreadCount || 0,
    })))
    chatList.sort((a, b) => b.sort - a.sort)
    conversations.value = chatList
    friends.value = (friendList || []).map((f) => ({
      friendId: f.friendId,
      nickname: f.nickname,
      avatar: f.avatar || '',
    }))
    // 排查日志：只打印"接口返回的原始数据"与"拼好的 chatList"，便于对齐字段
    console.log('[loadAll][raw] groups =', JSON.stringify(groups))
    console.log('[loadAll][raw] friendList =', JSON.stringify(friendList))
    console.log('[loadAll][built] chatList =', JSON.stringify(chatList))
    syncTabBadge()
  }

  // 收到实时群聊消息：按 groupId 删除旧会话，用最新消息构造新项插入首位（置顶）
  const applyRealtimeGroup = async (groupId, data) => {
    const index = conversations.value.findIndex(
        (item) => item.type === 'GROUP' && Number(item.id) === Number(groupId)
    )
    if (index === -1) {
      // 列表里还没有这个会话（比如刚加入的新群），直接重新拉取一次
      await loadAll()
      return
    }
    const old = conversations.value[index]
    const isActive = activeConversation.value &&
        activeConversation.value.type === 'GROUP' &&
        Number(activeConversation.value.id) === Number(groupId)
    conversations.value.splice(index, 1)
    conversations.value.unshift({
      type: 'GROUP',
      id: groupId,
      nickname: old.nickname,
      avatar: old.avatar || '',
      lastMessage: formatLastPreview(data.content, data.createTime, data.msgType),
      time: formatTime(data.createTime),
      unread: isActive ? 0 : (old.unread || 0) + 1,
    })
    syncTabBadge()
  }

  // 收到实时私聊消息：找到/创建与好友的会话，用最新消息置顶
  const applyRealtimeUser = async (data) => {
    if (currentUserId.value == null) return
    const fromId = Number(data.fromUserId)
    const toId = Number(data.toUserId)
    const friendId = fromId === currentUserId.value ? toId : fromId
    const index = conversations.value.findIndex(
        (item) => item.type === 'USER' && Number(item.id) === Number(friendId)
    )
    if (index === -1) {
      await loadAll()
      return
    }
    const old = conversations.value[index]
    // 已读/未读标记只属于"我发出的最后一条消息"；对方发来新消息后，最后一条已变为对方的，标记清空
    const lastMsgStatus = fromId === currentUserId.value ? data.status : null
    // 正在本会话聊天页内，或发送方是本人时，不累计未读
    const isActive = activeConversation.value &&
        activeConversation.value.type === 'USER' &&
        Number(activeConversation.value.id) === Number(friendId)
    const unread = (fromId === currentUserId.value || isActive) ? (old.unread || 0) : (old.unread || 0) + 1
    conversations.value.splice(index, 1)
    conversations.value.unshift({
      type: 'USER',
      id: old.id,
      nickname: old.nickname,
      avatar: old.avatar || '',
      lastMessage: formatLastPreview(data.content, data.createTime, data.msgType),
      time: formatTime(data.createTime),
      lastMsgStatus,
      unread,
    })
    syncTabBadge()
  }

  // 收到对方已读回执：更新对应会话"最后一条我的消息"为已读
  const applyReadReceipt = (raw) => {
    if (currentUserId.value == null || raw.chatType !== 'USER' || !raw.data) return
    const fromId = Number(raw.data.fromUserId)
    const toId = Number(raw.data.toUserId)
    if (Number(raw.data.toUserId) !== currentUserId.value) return
    const friendId = fromId === currentUserId.value ? toId : fromId
    const item = conversations.value.find(
        (it) => it.type === 'USER' && Number(it.id) === Number(friendId)
    )
    // 已读回执只作用于"我发出的最后一条消息"（其状态非 null）；
    // 若对方已抢先发来新消息、最后一条已变成对方的（状态为 null），则不再标记已读
    if (item && item.lastMsgStatus != null) item.lastMsgStatus = 'READED'
  }

  // envelope: { type: 'CHAT', chatType: 'GROUP'|'USER', groupId | toUserId, data }
  const dispatch = async (raw) => {
    if (!raw) return
    if (raw.type === 'READ') {
      applyReadReceipt(raw)
      return // 已读回执不响
    }
    if (raw.type === 'NOTICE') {
      // 好友申请等通知：累计未读数并同步通讯录角标，
      // 同时广播给当前打开的相关页面（如申请列表页）触发刷新
      friendRequestUnread.value += 1
      syncContactsBadge()
      uni.$emit('friendRequestNotice', raw)
      playMsgTip('NOTICE') // 低频且重要，不节流
      return
    }
    if (raw.type !== 'CHAT') return
    if (raw.chatType === 'GROUP') {
      // 文本/图片/文件均为有效 CHAT：图片与文件消息的 content 为空，需按 image/file 兜底判断
      const hasBody = raw.data && (raw.data.content != null || raw.data.image != null || raw.data.file != null)
      if (raw.groupId == null || !hasBody) return
      // 自己发的、或正打开着这个群（人在看）不响；其余走群聊 60s 冷却
      const isMine = Number(raw.data.senderId) === Number(currentUserId.value)
      const isActive = activeConversation.value &&
          activeConversation.value.type === 'GROUP' &&
          Number(activeConversation.value.id) === Number(raw.groupId)
      if (!isMine && !isActive) playMsgTip('GROUP')
      await applyRealtimeGroup(Number(raw.groupId), raw.data)
    } else if (raw.chatType === 'USER') {
      const hasBody = raw.data && (raw.data.content != null || raw.data.image != null || raw.data.file != null)
      if (!hasBody) return
      // 自己发的、或正打开着这个会话不响；其余走私聊 15s 冷却
      const isMine = Number(raw.data.fromUserId) === Number(currentUserId.value)
      const fromId = Number(raw.data.fromUserId)
      const toId = Number(raw.data.toUserId)
      const friendId = isMine ? toId : fromId
      const isActive = activeConversation.value &&
          activeConversation.value.type === 'USER' &&
          Number(activeConversation.value.id) === friendId
      if (!isMine && !isActive) playMsgTip('USER')
      await applyRealtimeUser(raw.data)
    }
  }

  // 进入会话即视为已读：本地清零未读并同步角标
  const markConversationRead = (type, id) => {
    const item = conversations.value.find(
        (it) => it.type === type && Number(it.id) === Number(id)
    )
    if (item && item.unread > 0) {
      item.unread = 0
      syncTabBadge()
    }
  }

  // 聊天页 onLoad/onUnload 告知当前打开会话，命中会话的实时消息不累加未读
  const enterConversation = (type, id) => {
    activeConversation.value = { type, id: Number(id) }
  }
  const leaveConversation = () => {
    activeConversation.value = null
  }

  // store 实例化时即注册唯一全局 WS 回调，全局推送与页面生命周期解耦
  onMessage(dispatch)

  return {
    conversations,
    friends,
    currentUserId,
    activeConversation,
    totalUnread,
    friendRequestUnread,
    loadAll,
    syncTabBadge,
    syncContactsBadge,
    loadFriendRequestUnread,
    markConversationRead,
    enterConversation,
    leaveConversation,
  }
})