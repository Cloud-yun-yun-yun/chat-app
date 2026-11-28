<script setup>
import { ref, nextTick } from 'vue'
import { onLoad, onUnload } from '@dcloudio/uni-app'
import { getGroupMessages, getUserBriefs, getCurrentUser, sendGroupMessage } from '../../api/bussiness.js'
import { onMessage } from '../../utils/ws'

const groupId = ref('')
const groupName = ref('')
const inputValue = ref('')
const messages = ref([])
const scrollBottomId = ref('') // 用于 scroll-into-view 滚动到底部
const usersMap = ref({}) // userId -> { nickname, avatar }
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

// 拉取历史消息
const loadHistory = async () => {
  try {
    const rawList = (await getGroupMessages(groupId.value)) || []
    await fillUsers(rawList)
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

// 订阅当前群聊实时消息
const bindRealtime = () => {
  unsubscribe = onMessage(async (raw) => {
    if (!raw || raw.type !== 'CHAT' || raw.chatType !== 'GROUP') return
    const data = raw.data
    if (!data || data.content == null) return
    if (Number(data.groupId) !== Number(groupId.value)) return
    // 自己发的消息不收（乐观更新已插入本地列表），这里只会是其他成员的消息
    await fillUsers([data])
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

// 群聊详情：展示群成员 / 我的昵称 / 邀请码，可退出群聊
const openGroupDetail = () => {
  uni.navigateTo({
    url: `/pages/message/groupDetail?groupId=${groupId.value}&groupName=${encodeURIComponent(groupName.value)}`,
  })
}

// 发送消息：HTTP 入队 + 本地乐观更新，服务器确认后校正为真实记录
const handleSend = async () => {
  const content = (inputValue.value || '').trim()
  if (!content) {
    uni.showToast({ title: '消息不能为空', icon: 'none' })
    return
  }
  inputValue.value = ''
  // 乐观更新：先把消息插入本地列表，HTTP 响应回来后再原位替换成完整记录
  const tempId = 'tmp-' + Date.now() + '-' + tempSeq++
  messages.value.push({
    id: tempId,
    mine: true,
    nickname: '我',
    avatar: '',
    senderId: currentUserId,
    content,
    time: formatTime(new Date().toISOString()),
  })
  scrollToBottom()
  try {
    const saved = await sendGroupMessage(groupId.value, content)
    await fillUsers([saved])
    const idx = messages.value.findIndex((m) => m.id === tempId)
    if (idx >= 0) messages.value.splice(idx, 1, toViewItem(saved))
    // 临时记录替换为真实记录后重新滚到底部（此时 DOM 已更新，且 id 已变化）
    scrollToBottom()
  } catch (e) {
    messages.value = messages.value.filter((m) => m.id !== tempId)
    uni.showToast({ title: '发送失败，请稍后重试', icon: 'none' })
  }
}

onLoad(async (query) => {
  groupId.value = query.groupId || ''
  groupName.value = decodeURIComponent(query.groupName || '群聊')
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
  <view class="chat-view-page">
    <view class="chat-view-header">
      <view class="header-left">
        <uni-icons type="left" size="30" @click="goBack"></uni-icons>
      </view>
      <view class="header-center">
        <text>{{ groupName }}</text>
      </view>
      <view class="header-right">
        <uni-icons type="bars" size="30" @click="openGroupDetail"></uni-icons>
      </view>
    </view>

    <!-- 中间消息滚动区 -->
    <scroll-view
        class="chat-view-body"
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
            <image v-if="msg.avatar" class="avatar-img" :src="msg.avatar" mode="aspectFill"/>
            <text v-else class="avatar-text">{{ msg.nickname[0] }}</text>
          </view>
        </view>
        <!-- 别人发的：左侧白色气泡 + 昵称 -->
        <view
            v-else
            :id="'msg-' + msg.id"
            class="msg-row msg-row-left"
        >
          <view class="msg-avatar">
            <image v-if="msg.avatar" class="avatar-img" :src="msg.avatar" mode="aspectFill"/>
            <text v-else class="avatar-text">{{ msg.nickname[0] }}</text>
          </view>
          <view class="msg-main">
            <text class="msg-nickname">{{ msg.nickname }}</text>
            <view class="msg-bubble bubble-other">
              <text class="msg-content">{{ msg.content }}</text>
            </view>
            <text class="msg-time">{{ msg.time }}</text>
          </view>
        </view>
      </template>
    </scroll-view>

    <view class="chat-view-foot">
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
.chat-view-page {
  background-color: #f8f8f8;
  height: 100vh;
  display: flex;
  flex-direction: column;
  position: relative;
  overflow: hidden;
}

.chat-view-header {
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
.header-center text{
  font-size: 34rpx;
  font-weight: bold;
  color: #333333;
}

.chat-view-body {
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
  font-size: 30rpx;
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

.msg-nickname {
  font-size: 22rpx;
  color: #999999;
  margin-bottom: 6rpx;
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

.chat-view-foot {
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