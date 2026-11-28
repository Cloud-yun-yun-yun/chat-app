<script setup>
import { ref, nextTick } from 'vue'
import { onLoad, onUnload } from '@dcloudio/uni-app'
import { getPrivateMessages, getCurrentUser, removeFriend, sendPrivateMessage } from '../../api/bussiness.js'
import { onMessage } from '../../utils/ws.js'

const friendId = ref('')
const friendName = ref('好友')
const friendAvatar = ref('')
const inputValue = ref('')
const messages = ref([])
const scrollBottomId = ref('') // 用于 scroll-into-view 滚动到底部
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

// 后端 PrivateMessage -> 前端渲染对象
const toViewItem = (raw) => {
  return {
    id: raw.id,
    mine: Number(raw.fromUserId) === currentUserId,
    content: raw.content,
    time: formatTime(raw.createTime),
  }
}

// 滚动到底部：绑定最后一条消息 id，触发 scroll-into-view
// 先清空再在 nextTick 后赋值：保证新节点已渲染（否则滚动落空），且同一 id 也能重复触发
const scrollToBottom = () => {
  if (messages.value.length === 0) return
  const last = messages.value[messages.value.length - 1]
  const target = 'msg-' + last.id
  scrollBottomId.value = ''
  nextTick(() => {
    scrollBottomId.value = target
  })
}

// 拉取私聊历史
const loadHistory = async () => {
  try {
    const rawList = (await getPrivateMessages(friendId.value)) || []
    messages.value = rawList.map(toViewItem)
    scrollToBottom()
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
    messages.value.push(toViewItem(data))
    scrollToBottom()
  })
}

const goBack = () => {
  if (getCurrentPages().length <= 1) {
    uni.switchTab({ url: '/pages/message/message' })
    return
  }
  uni.navigateBack()
}

// 发送消息：HTTP 入队 + 本地乐观更新，服务器确认后校正为真实记录
const handleSend = async () => {
  const content = (inputValue.value || '').trim()
  if (!content) {
    uni.showToast({ title: '消息不能为空', icon: 'none' })
    return
  }
  inputValue.value = ''
  // 乐观更新：本地先行插入，失败再回滚；HTTP 响应只用来带真实 id 原位回写
  const tempId = 'tmp-' + Date.now() + '-' + tempSeq++
  const optimistic = {
    id: tempId,
    mine: true,
    content,
    time: formatTime(new Date().toISOString()),
  }
  messages.value.push(optimistic)
  scrollToBottom()
  try {
    const saved = await sendPrivateMessage(Number(friendId.value), content)
    const idx = messages.value.findIndex((m) => m.id === tempId)
    if (idx >= 0) messages.value.splice(idx, 1, toViewItem(saved))
    // 临时记录替换为真实记录后重新滚到底部（此时 DOM 已更新，且 id 已变化）
    scrollToBottom()
  } catch (e) {
    messages.value = messages.value.filter((m) => m.id !== tempId)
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
  <view class="friend-chat-page">
    <view class="friend-chat-header">
      <view class="header-left">
        <uni-icons type="left" size="30" @click="goBack"></uni-icons>
      </view>
      <view class="header-center">
        <text>{{ friendName }}</text>
      </view>
      <view class="header-right">
        <uni-icons type="more" size="30" @click="openMenu"></uni-icons>
      </view>
    </view>

    <!-- 中间消息滚动区 -->
    <scroll-view
        class="friend-chat-body"
        scroll-y
        :scroll-into-view="scrollBottomId"
        scroll-with-animation
    >
      <view v-if="messages.length === 0" class="empty-tip">
        <text>暂无消息，来打个招呼吧~</text>
      </view>
      <template v-for="msg in messages" :key="msg.id">
        <!-- 自己发的：右侧蓝色气泡 -->
        <view
            v-if="msg.mine"
            :id="'msg-' + msg.id"
            class="msg-row msg-row-right"
        >
          <view class="msg-main">
            <view class="msg-bubble bubble-mine">
              <text class="msg-content">{{ msg.content }}</text>
            </view>
            <text class="msg-time">{{ msg.time }}</text>
          </view>
          <view class="msg-avatar">
            <text v-if="!friendAvatar" class="avatar-text">我</text>
            <image v-else class="avatar-img" :src="friendAvatar" mode="aspectFill"/>
          </view>
        </view>
        <!-- 好友发的：左侧白色气泡 -->
        <view
            v-else
            :id="'msg-' + msg.id"
            class="msg-row msg-row-left"
        >
          <view class="msg-avatar">
            <image v-if="friendAvatar" class="avatar-img" :src="friendAvatar" mode="aspectFill"/>
            <text v-else class="avatar-text">{{ friendName[0] }}</text>
          </view>
          <view class="msg-main">
            <view class="msg-bubble bubble-other">
              <text class="msg-content">{{ msg.content }}</text>
            </view>
            <text class="msg-time">{{ msg.time }}</text>
          </view>
        </view>
      </template>
    </scroll-view>

    <view class="friend-chat-foot">
      <uni-easyinput
          class="custom-input"
          maxlength="500"
          placeholder="请输入信息"
          confirm-type="send"
          @confirm="handleSend"
          v-model="inputValue"
      />
      <uni-icons type="plus" class="custom-icon" size="30"></uni-icons>
    </view>
  </view>
</template>

<style scoped>
.friend-chat-page {
  background-color: #f8f8f8;
  height: 100vh;
  display: flex;
  flex-direction: column;
  position: relative;
  overflow: hidden;
}

.friend-chat-header {
  height: 50px;
  background-color: #ffffff;
  display: flex;
  align-items: center;
  position: relative;
  border-bottom: 1px solid #eeeeee;
  z-index: 100;
  flex-shrink: 0;
}

.header-left,
.header-right {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  padding: 0 12px;
}

.header-center {
  flex: 1;
  text-align: center;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.header-center text {
  font-size: 34rpx;
  font-weight: bold;
  color: #333333;
}

.friend-chat-body {
  flex: 1;
  min-height: 0;
  padding: 10px 12px;
  box-sizing: border-box;
}

.empty-tip {
  padding: 80rpx 0;
  display: flex;
  align-items: center;
  justify-content: center;
}
.empty-tip text {
  font-size: 26rpx;
  color: #999999;
}

/* ---- 消息行 ---- */
.msg-row {
  display: flex;
  align-items: flex-start;
  margin-bottom: 20rpx;
}

/* 我方消息：整行靠右，DOM 顺序为 [气泡, 头像]，因此气泡在左、头像在最右 */
.msg-row-right {
  justify-content: flex-end;
}

.msg-avatar {
  width: 76rpx;
  height: 76rpx;
  border-radius: 50%;
  background-color: #dce9ff;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  flex-shrink: 0;
}
.avatar-img {
  width: 100%;
  height: 100%;
}
.avatar-text {
  font-size: 28rpx;
  color: #007aff;
  font-weight: bold;
}

.msg-main {
  display: flex;
  flex-direction: column;
  max-width: 70%;
  margin: 0 16rpx;
}

.msg-row-right .msg-main {
  align-items: flex-end;
}

.msg-bubble {
  border-radius: 12rpx;
  padding: 16rpx 20rpx;
}
.bubble-mine {
  background-color: #007aff;
}
.bubble-other {
  background-color: #ffffff;
  border: 1rpx solid #eeeeee;
}
.msg-content {
  font-size: 30rpx;
  color: #333333;
  word-break: break-all;
}
.bubble-mine .msg-content {
  color: #ffffff;
}

.msg-time {
  font-size: 22rpx;
  color: #bbbbbb;
  margin-top: 6rpx;
}
.msg-row-right .msg-time {
  align-self: flex-end;
  text-align: right;
}

.friend-chat-foot {
  height: 60px;
  background-color: #ffffff;
  flex-shrink: 0;
  border-top: 1px solid #eeeeee;
  box-sizing: border-box;
  padding: 8rpx 16rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 15rpx;
}
.custom-input {
  flex: 1;
}
</style>