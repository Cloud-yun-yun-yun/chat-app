<script setup>
import { ref } from 'vue'
import { onLoad, onUnload } from '@dcloudio/uni-app'
import { getPrivateMessages, getCurrentUser, removeFriend, sendPrivateMessage } from '../../api/bussiness.js'
import { onMessage } from '../../utils/ws.js'

const chatRef = ref(null)

const friendId = ref('')
const friendName = ref('好友')
const friendAvatar = ref('')
const myAvatar = ref('')
const myNickname = ref('')
let currentUserId = null
let unsubscribe = null
let tempSeq = 0

const pad = (n) => (n < 10 ? '0' + n : '' + n)

// 时间格式化：今天显示 时:分，今年显示 M月D日，更早显示 年/月/日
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
  if (date.getFullYear() === now.getFullYear()) {
    return `${date.getMonth() + 1}月${date.getDate()}日`
  }
  return `${date.getFullYear()}年${date.getMonth() + 1}月${date.getDate()}日`
}

// 后端 PrivateMessage -> 前端渲染对象（两侧头像/昵称按消息方向取自己的或好友的）
const toViewItem = (raw) => {
  const mine = Number(raw.fromUserId) === currentUserId
  return {
    id: raw.id,
    mine,
    avatar: mine ? myAvatar.value : friendAvatar.value,
    nickname: mine ? myNickname.value : friendName.value,
    content: raw.content,
    time: formatTime(raw.createTime),
  }
}

// 拉取私聊历史
const loadHistory = async () => {
  try {
    const rawList = (await getPrivateMessages(friendId.value)) || []
    chatRef.value?.setMessages(rawList.map(toViewItem))
  } catch (e) {
    // 错误提示已由 request 统一处理
  }
}

// 加载当前登录用户 id，用于区分左右气泡
const loadCurrentUser = async () => {
  try {
    const user = await getCurrentUser()
    currentUserId = user ? user.id : null
    myAvatar.value = user?.avatar || ''
    myNickname.value = user?.nickname || ''
  } catch (e) {
    currentUserId = null
  }
}

// 订阅当前私聊的实时消息：仅处理涉及"我"与当前好友的消息
const bindRealtime = () => {
  unsubscribe = onMessage(async (raw) => {
    if (!raw || raw.type !== 'CHAT' || raw.chatType !== 'USER') return
    const data = raw.data
    if (!data || data.content == null) return
    const fId = Number(friendId.value)
    const fromId = Number(data.fromUserId)
    const toId = Number(data.toUserId)
    const relevant =
        (fromId === currentUserId && toId === fId) ||
        (fromId === fId && toId === currentUserId)
    if (!relevant) return
    // 只可能是好友发来的消息（自己不收回显），直接追加到列表
    chatRef.value?.pushMessage(toViewItem(data))
  })
}

// 发送消息：HTTP 入队 + 本地乐观更新，服务器确认后校正为真实记录
const handleSend = async (content) => {
  // 乐观更新：本地先行插入，失败再回滚；HTTP 响应只用来带真实 id 原位回写
  const tempId = 'tmp-' + Date.now() + '-' + tempSeq++
  chatRef.value?.pushMessage({
    id: tempId,
    mine: true,
    content,
    time: formatTime(new Date().toISOString()),
  })
  try {
    const saved = await sendPrivateMessage(Number(friendId.value), content)
    chatRef.value?.replaceMessage(tempId, toViewItem(saved))
  } catch (e) {
    chatRef.value?.removeMessage(tempId)
    uni.showToast({ title: '发送失败，请稍后重试', icon: 'none' })
  }
}

// 右上角菜单：删除好友
const openMenu = () => {
  uni.showActionSheet({
    itemList: ['删除好友'],
    success: (res) => {
      if (res.tapIndex === 0) {
        handleDeleteFriend()
      }
    },
  })
}

const handleDeleteFriend = () => {
  uni.showModal({
    title: '删除好友',
    content: `删除后你们将互相移除好友关系，确定删除「${friendName.value}」吗？`,
    success: async (res) => {
      if (!res.confirm) return
      try {
        await removeFriend(friendId.value)
        uni.showToast({ title: '已删除好友', icon: 'none' })
        if (getCurrentPages().length <= 1) {
          uni.switchTab({ url: '/pages/message/message' })
        } else {
          uni.navigateBack()
        }
      } catch (e) {
        // 错误提示已由 request 统一处理
      }
    },
  })
}

onLoad(async (query) => {
  friendId.value = query.friendId || ''
  friendName.value = decodeURIComponent(query.friendName || '好友')
  friendAvatar.value = query.avatar ? decodeURIComponent(query.avatar) : ''
  await loadCurrentUser()
  await loadHistory()
  bindRealtime()
})

onUnload(() => {
  if (unsubscribe) {
    unsubscribe()
    unsubscribe = null
  }
})
</script>

<template>
  <chat-view
      ref="chatRef"
      :title="friendName"
      right-icon="more"
      :show-nickname="false"
      @right-click="openMenu"
      @send="handleSend"
  />
</template>