<script setup>
import { ref } from 'vue'
import { onLoad, onUnload } from '@dcloudio/uni-app'
import { getGroupMessages, getUserBriefs, getCurrentUser, sendGroupMessage, markGroupMessagesRead, getGroupReadCount, uploadImage, uploadFileAttachment } from '../../api/bussiness.js'
import { onMessage } from '../../utils/ws'
import { useMessageStore } from '../../stores/message.js'

const messageStore = useMessageStore()
const chatRef = ref(null)

const groupId = ref('')
const groupName = ref('群聊')
const usersMap = ref({}) // userId -> { nickname, avatar }
let currentUserId = null
let unsubscribe = null
let tempSeq = 0
let lastMsgId = 0 // 当前展示的最后一条消息 id，作为已读游标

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
  if (diffDays === 1) {
    return '昨天'
  }
  if (date.getFullYear() === now.getFullYear()) {
    return `${date.getMonth() + 1}月${date.getDate()}日`
  }
  return `${date.getFullYear()}年${date.getMonth() + 1}月${date.getDate()}日`
}

// 批量补全消息发送者的昵称头像信息
const fillUsers = async (rawList) => {
  const ids = [...new Set(rawList.map((m) => m.senderId))].filter(
    (id) => id && !usersMap.value[id]
  )
  if (ids.length === 0) return
  try {
    const briefMap = await getUserBriefs(ids)
    usersMap.value = { ...usersMap.value, ...briefMap }
  } catch (e) {
    // 错误提示已由 request 统一处理
  }
}

// 后端 GroupMessage -> 前端渲染对象
const toViewItem = (raw) => {
  const user = usersMap.value[raw.senderId] || {}
  return {
    id: raw.id,
    mine: raw.senderId === currentUserId,
    nickname: raw.senderName || user.nickname || '成员',
    avatar: user.avatar || '',
    senderId: raw.senderId,
    content: raw.content,
    msgType: raw.msgType || 'TEXT',
    audio: raw.audio,
    audioDuration: raw.audioDuration,
    image: raw.image,
    fileName: raw.fileName,
    file: raw.file,
    fileSize: raw.fileSize,
    time: formatTime(raw.createTime),
    readCount: raw.readCount,
  }
}

// 拉取历史消息
const loadHistory = async () => {
  try {
    const rawList = (await getGroupMessages(groupId.value)) || []
    await fillUsers(rawList)
    chatRef.value?.setMessages(rawList.map(toViewItem))
    // 进入群聊页即视为已读：以最后一条消息 id 为已读游标，推动服务端记录与队列通知
    const lastId = rawList.reduce((max, r) => Math.max(max, Number(r.id) || 0), 0)
    if (lastId > 0) {
      lastMsgId = lastId
      markGroupMessagesRead(groupId.value, lastId).catch(() => {})
      loadReadCount(lastId)
    }
  } catch (e) {
    // 错误提示已由 request 统一处理
  }
}

// 拉取权威已读人数：返回 { messageId, readCount }，按 messageId 直接覆盖对应消息的已读人数
const loadReadCount = async (messageId) => {
  if (!messageId) return
  try {
    const vo = await getGroupReadCount(groupId.value, messageId)
    if (vo && vo.messageId != null) {
      chatRef.value?.updateReadCount(vo.messageId, vo.readCount != null ? vo.readCount : 0)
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
  } catch (e) {
    currentUserId = null
  }
}

// 订阅当前群聊实时消息：新消息 + 群成员已读事件
const bindRealtime = () => {
  unsubscribe = onMessage(async (raw) => {
    if (!raw || raw.chatType !== 'GROUP') return
    const gId = Number(groupId.value)
    if (raw.type === 'READ') {
      // 群内其他成员已读：实时刷新最后一条消息的已读人数
      const data = raw.data
      if (!data || Number(data.groupId) !== gId) return
      loadReadCount(lastMsgId)
      return
    }
    if (raw.type !== 'CHAT') return
    const data = raw.data
    if (!data || data.id == null) return
    if (Number(data.groupId) !== gId) return
    // 自己发出的消息只走"乐观插入 + HTTP 响应替换"，WS 推回的一律忽略，避免重复追加
    if (Number(data.senderId) === Number(currentUserId)) return
    await fillUsers([data])
    chatRef.value?.pushMessage(toViewItem(data))
    // 正在群聊页内收到消息即视为已读：推进已读游标并刷新权威已读人数
    lastMsgId = Number(data.id)
    markGroupMessagesRead(gId, lastMsgId).catch(() => {})
    loadReadCount(lastMsgId)
  })
}

// 群聊详情：展示群成员 / 我的昵称 / 邀请码，可退出群聊
const openGroupDetail = () => {
  uni.navigateTo({
    url: `/pages/message/groupDetail?groupId=${groupId.value}&groupName=${encodeURIComponent(groupName.value)}`,
  })
}

// 发送消息：HTTP 入队 + 本地乐观更新，服务器确认后校正为真实记录
const handleSend = async (content) => {
  // 乐观更新：先把消息插入本地列表，HTTP 响应回来后再原位替换成完整记录
  const tempId = 'tmp-' + Date.now() + '-' + tempSeq++
  chatRef.value?.pushMessage({
    id: tempId,
    mine: true,
    nickname: '我',
    avatar: '',
    senderId: currentUserId,
    content,
    time: formatTime(new Date().toISOString()),
  })
  try {
    const saved = await sendGroupMessage(groupId.value, content)
    await fillUsers([saved])
    chatRef.value?.replaceMessage(tempId, toViewItem(saved))
    // 自己发送后即视为已读：推进已读游标并刷新最后一条消息的已读人数
    lastMsgId = Number(saved.id)
    markGroupMessagesRead(groupId.value, lastMsgId).catch(() => {})
    loadReadCount(lastMsgId)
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
    nickname: '我',
    avatar: '',
    senderId: currentUserId,
    msgType: 'AUDIO',
    audio: key,
    audioDuration: duration,
    time: formatTime(new Date().toISOString()),
  })
  try {
    const saved = await sendGroupMessage(groupId.value, '', 'AUDIO', key, duration)
    await fillUsers([saved])
    chatRef.value?.replaceMessage(tempId, toViewItem(saved))
    // 自己发送后即视为已读：推进已读游标并刷新最后一条消息的已读人数
    lastMsgId = Number(saved.id)
    markGroupMessagesRead(groupId.value, lastMsgId).catch(() => {})
    loadReadCount(lastMsgId)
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
    nickname: '我',
    avatar: '',
    senderId: currentUserId,
    msgType: 'IMAGE',
    image: path,
    time: formatTime(new Date().toISOString()),
  })
  try {
    uni.showLoading({ title: '发送中' })
    const { key } = await uploadImage(path)
    uni.hideLoading()
    const saved = await sendGroupMessage(groupId.value, '', 'IMAGE', null, null, key)
    await fillUsers([saved])
    chatRef.value?.replaceMessage(tempId, toViewItem(saved))
    lastMsgId = Number(saved.id)
    markGroupMessagesRead(groupId.value, lastMsgId).catch(() => {})
    loadReadCount(lastMsgId)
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
    nickname: '我',
    avatar: '',
    senderId: currentUserId,
    msgType: 'FILE',
    file: path,
    fileName: name,
    fileSize: size,
    time: formatTime(new Date().toISOString()),
  })
  try {
    uni.showLoading({ title: '发送中' })
    const { key } = await uploadFileAttachment(path)
    uni.hideLoading()
    const saved = await sendGroupMessage(groupId.value, '', 'FILE', null, null, null, name, key, size)
    await fillUsers([saved])
    chatRef.value?.replaceMessage(tempId, toViewItem(saved))
    lastMsgId = Number(saved.id)
    markGroupMessagesRead(groupId.value, lastMsgId).catch(() => {})
    loadReadCount(lastMsgId)
  } catch (e) {
    uni.hideLoading()
    chatRef.value?.removeMessage(tempId)
    uni.showToast({ title: '发送失败，请稍后重试', icon: 'none' })
  }
}

onLoad(async (query) => {
  groupId.value = query.groupId || ''
  groupName.value = decodeURIComponent(query.groupName || '群聊')
  await loadCurrentUser()
  await loadHistory()
  bindRealtime()
  // 通知全局 store：当前打开的会话，命中此会话的实时消息不累加未读
  messageStore.enterConversation('GROUP', groupId.value)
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
      :title="groupName"
      right-icon="bars"
      :show-nickname="true"
      @right-click="openGroupDetail"
      @send="handleSend"
      @send-audio="handleSendAudio"
      @send-image="handleSendImage"
      @send-file="handleSendFile"
  />
</template>