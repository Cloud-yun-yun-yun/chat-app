<script setup>
import { ref } from 'vue'
import { onLoad, onUnload } from '@dcloudio/uni-app'
import {
  getPrivateMessages,
  getCurrentUser,
  getUserBriefs,
  removeFriend,
  sendPrivateMessage,
  markPrivateMessagesRead,
  uploadImage,
  uploadFileAttachment,
} from '../../api/bussiness.js'
import { onMessage } from '../../utils/ws.js'
import { useMessageStore } from '../../stores/message.js'

const messageStore = useMessageStore()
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
    msgType: raw.msgType || 'TEXT',
    audio: raw.audio,
    audioDuration: raw.audioDuration,
    image: raw.image,
    fileName: raw.fileName,
    file: raw.file,
    fileSize: raw.fileSize,
    time: formatTime(raw.createTime),
    status: raw.status,
  }
}

// 拉取私聊历史
const loadHistory = async () => {
  try {
    const rawList = (await getPrivateMessages(friendId.value)) || []
    chatRef.value?.setMessages(rawList.map(toViewItem))
    // 进入聊天页即视为已读：把对方发给我的最后一条消息 id 作为已读游标
    const lastInboundId = rawList
        .filter((r) => Number(r.fromUserId) !== currentUserId)
        .reduce((max, r) => Math.max(max, Number(r.id) || 0), 0)
    if (lastInboundId > 0) {
      markPrivateMessagesRead(friendId.value, lastInboundId).catch(() => {})
    }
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

// 服务端按 id 补全好友资料（权威数据源）。
// 原实现头像依赖 URL 的 avatar 参数，但各跳转入口都没传，导致对方头像恒为空、只显示首字母。
const loadFriendBrief = async () => {
  if (!friendId.value) return
  try {
    const briefMap = await getUserBriefs([friendId.value])
    const brief = briefMap?.[friendId.value] || briefMap?.[Number(friendId.value)] || {}
    if (brief.avatar) friendAvatar.value = brief.avatar
    if (brief.nickname) friendName.value = brief.nickname
  } catch (e) {
    // 补全失败时保留 URL 参数里的昵称/头像兜底
  }
}

// 订阅当前私聊的实时消息：新消息 + 对方已读回执
const bindRealtime = () => {
  unsubscribe = onMessage(async (raw) => {
    if (!raw || raw.chatType !== 'USER') return
    const fId = Number(friendId.value)
    if (raw.type === 'READ') {
      // 对方已读回执：把 id <= lastMsgId 的我方消息置为已读
      const data = raw.data
      if (!data || Number(data.toUserId) !== currentUserId) return
      if (Number(data.fromUserId) === fId) {
        chatRef.value?.markRead(data.lastMsgId)
      }
      return
    }
    if (raw.type !== 'CHAT') return
    const data = raw.data
    if (!data || data.id == null) return
    const fromId = Number(data.fromUserId)
    const toId = Number(data.toUserId)
    const relevant =
        (fromId === currentUserId && toId === fId) ||
        (fromId === fId && toId === currentUserId)
    if (!relevant) return
    // 只可能是好友发来的消息（自己不收回显），直接追加到列表
    chatRef.value?.pushMessage(toViewItem(data))
    // 正在聊天页内视为已读：推进服务端已读游标，返回会话列表时未读数才正确
    if (fromId === fId && toId === currentUserId && data.id != null) {
      markPrivateMessagesRead(fId, Number(data.id)).catch(() => {})
    }
  })
}

// 发送消息：HTTP 入队 + 本地乐观更新，服务器确认后校正为真实记录
const handleSend = async (content) => {
  // 乐观更新：本地先行插入，失败再回滚；HTTP 响应只用来带真实 id 原位回写
  const tempId = 'tmp-' + Date.now() + '-' + tempSeq++
  chatRef.value?.pushMessage({
    id: tempId,
    mine: true,
    avatar: myAvatar.value,
    nickname: myNickname.value,
    content,
    time: formatTime(new Date().toISOString()),
    status: 'DELIVERED',
  })
  try {
    const saved = await sendPrivateMessage(Number(friendId.value), content)
    chatRef.value?.replaceMessage(tempId, toViewItem(saved))
  } catch (e) {
    chatRef.value?.removeMessage(tempId)
    uni.showToast({ title: '发送失败，请稍后重试', icon: 'none' })
  }
}

// 发送语音：uploadAudio({key,url,duration}) 已由 chat-view 从 recorder util 获得
const handleSendAudio = async ({ key, duration }) => {
  const tempId = 'tmp-' + Date.now() + '-' + tempSeq++
  chatRef.value?.pushMessage({
    id: tempId,
    mine: true,
    avatar: myAvatar.value,
    nickname: myNickname.value,
    msgType: 'AUDIO',
    audio: key,
    audioDuration: duration,
    time: formatTime(new Date().toISOString()),
    status: 'DELIVERED',
  })
  try {
    const saved = await sendPrivateMessage(Number(friendId.value), '', 'AUDIO', key, duration)
    chatRef.value?.replaceMessage(tempId, toViewItem(saved))
  } catch (e) {
    chatRef.value?.removeMessage(tempId)
    uni.showToast({ title: '发送失败，请稍后重试', icon: 'none' })
  }
}

// 发送图片：先上传对象存储拿到 key，再作为 IMAGE 消息发出；本地路径先占位乐观展示
const handleSendImage = async (path) => {
  const tempId = 'tmp-' + Date.now() + '-' + tempSeq++
  chatRef.value?.pushMessage({
    id: tempId,
    mine: true,
    avatar: myAvatar.value,
    nickname: myNickname.value,
    msgType: 'IMAGE',
    image: path,
    time: formatTime(new Date().toISOString()),
    status: 'DELIVERED',
  })
  try {
    uni.showLoading({ title: '发送中' })
    const { key } = await uploadImage(path)
    uni.hideLoading()
    const saved = await sendPrivateMessage(Number(friendId.value), '', 'IMAGE', null, null, key)
    chatRef.value?.replaceMessage(tempId, toViewItem(saved))
  } catch (e) {
    uni.hideLoading()
    chatRef.value?.removeMessage(tempId)
    uni.showToast({ title: '发送失败，请稍后重试', icon: 'none' })
  }
}

// 发送文件：先上传对象存储拿到 key，再作为 FILE 消息发出，文件卡片先占位乐观展示
const handleSendFile = async ({ path, name, size }) => {
  const tempId = 'tmp-' + Date.now() + '-' + tempSeq++
  chatRef.value?.pushMessage({
    id: tempId,
    mine: true,
    avatar: myAvatar.value,
    nickname: myNickname.value,
    msgType: 'FILE',
    file: path,
    fileName: name,
    fileSize: size,
    time: formatTime(new Date().toISOString()),
    status: 'DELIVERED',
  })
  try {
    uni.showLoading({ title: '发送中' })
    const { key } = await uploadFileAttachment(path)
    uni.hideLoading()
    const saved = await sendPrivateMessage(Number(friendId.value), '', 'FILE', null, null, null, name, key, size)
    chatRef.value?.replaceMessage(tempId, toViewItem(saved))
  } catch (e) {
    uni.hideLoading()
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
  await loadFriendBrief()
  await loadHistory()
  bindRealtime()
  // 通知全局 store：当前打开的会话，命中此会话的实时消息不累加未读
  messageStore.enterConversation('USER', friendId.value)
})

onUnload(() => {
  if (unsubscribe) {
    unsubscribe()
    unsubscribe = null
  }
  messageStore.leaveConversation()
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
      @send-audio="handleSendAudio"
      @send-image="handleSendImage"
      @send-file="handleSendFile"
  />
</template>