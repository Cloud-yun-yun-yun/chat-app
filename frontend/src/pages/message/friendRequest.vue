<script setup>
import { ref } from 'vue'
import { onLoad, onUnload } from '@dcloudio/uni-app'
import { listFriendRequests, handleFriendRequest, markFriendRequestsRead } from '../../api/bussiness.js'
import { useMessageStore } from '../../stores/message.js'

const messageStore = useMessageStore()
const requests = ref([])
const loading = ref(false)

// 收到的待处理且未读的申请才显示"新"标记
const isNew = (item) =>
  item.direction === 'IN' && item.status === 0 && item.toUserRead === 0

const statusText = (status) => {
  if (status === 0) return '等待验证'
  if (status === 1) return '已同意'
  if (status === 2) return '已拒绝'
  return ''
}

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

const loadRequests = async () => {
  loading.value = true
  try {
    const list = (await listFriendRequests()) || []
    requests.value = list.map((r) => ({
      ...r,
      time: formatTime(r.createTime),
    }))
  } catch (e) {
    // 错误提示已由 request 统一处理
  } finally {
    loading.value = false
  }
}

// 进入申请页视为已查看：把收到的未读申请标记为已读，并同步清零 store 未读与通讯录角标
const markRead = async () => {
  try {
    await markFriendRequestsRead()
    await messageStore.loadFriendRequestUnread()
  } catch (e) {
    // 标记失败不影响列表展示，忽略
  }
}

const handle = async (requestId, accept) => {
  try {
    await handleFriendRequest({ requestId, accept })
    uni.showToast({ title: accept ? '已同意，你们现在是好友了' : '已拒绝该申请', icon: 'none' })
    await loadRequests()
    // 处理完毕后同步未读状态（已同意的申请不再计入未读）
    await messageStore.loadFriendRequestUnread()
  } catch (e) {
    // 错误提示已由 request 统一处理
  }
}

const goBack = () => {
  if (getCurrentPages().length <= 1) {
    uni.switchTab({ url: '/pages/message/message' })
    return
  }
  uni.navigateBack()
}

// 收到好友申请实时通知：刷新列表（新申请到达时展示未读标记）
const onFriendRequestNotice = async (raw) => {
  if (!raw || raw.chatType !== 'NOTICE' || !raw.data) return
  await loadRequests()
  await markRead()
}

onLoad(() => {
  loadRequests().then(() => markRead())
  uni.$on('friendRequestNotice', onFriendRequestNotice)
})

onUnload(() => {
  uni.$off('friendRequestNotice', onFriendRequestNotice)
})
</script>

<template>
  <view class="friend-request-page">
    <view class="status-bar-placeholder"></view>

    <view class="req-header">
      <view class="header-left">
        <uni-icons type="left" size="30" @click="goBack"></uni-icons>
      </view>
      <view class="header-center">
        <text>好友申请</text>
      </view>
      <view class="header-right"></view>
    </view>

    <view v-if="loading" class="loading-tip">
      <text>加载中...</text>
    </view>

    <template v-else>
      <view v-if="requests.length === 0" class="empty-tip">
        <text>暂无好友申请</text>
      </view>
      <scroll-view class="req-body" scroll-y v-else>
        <view
            v-for="item in requests"
            :key="'r-' + item.requestId"
            class="req-item"
        >
          <avatar
              :avatar="item.direction === 'OUT' ? item.toAvatar : item.fromAvatar"
              :nickname="item.direction === 'OUT' ? item.toName : item.fromName"
              :size="88"
          />
          <view class="req-main">
            <view class="req-name-row">
              <text class="req-name">{{
                  item.direction === 'OUT' ? item.toName : item.fromName
                }}</text>
              <text v-if="isNew(item)" class="new-dot">新</text>
              <text class="direction-tag" :class="item.direction === 'OUT' ? 'tag-out' : 'tag-in'">{{
                  item.direction === 'OUT' ? '我发出的' : '收到的申请'
                }}</text>
            </view>
            <text v-if="item.message" class="req-message">{{ item.message }}</text>
            <text v-else class="req-message">{{
                item.direction === 'OUT' ? '向对方请求添加好友' : '请求添加你为好友'
              }}</text>
            <text class="req-time">{{ item.time }}</text>
          </view>
          <view class="req-actions">
            <template v-if="item.direction === 'IN' && item.status === 0">
              <button class="action-btn reject" @click="handle(item.requestId, false)">拒绝</button>
              <button class="action-btn accept" @click="handle(item.requestId, true)">同意</button>
            </template>
            <text
                v-else
                class="req-status"
                :class="item.direction === 'OUT' ? 'status-out' : ''"
            >{{ statusText(item.status) }}</text>
          </view>
        </view>
      </scroll-view>
    </template>
  </view>
</template>

<style scoped>
.friend-request-page {
  background-color: #f8f8f8;
  height: 100vh;
  display: flex;
  flex-direction: column;
  position: relative;
  overflow: hidden;
}

.req-header {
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

.req-body {
  flex: 1;
  min-height: 0;
  padding: 20rpx 24rpx;
  box-sizing: border-box;
}

.loading-tip,
.empty-tip {
  padding: 120rpx 0;
  display: flex;
  align-items: center;
  justify-content: center;
}
.loading-tip text,
.empty-tip text {
  font-size: 28rpx;
  color: #999999;
}

.req-item {
  display: flex;
  align-items: center;
  background-color: #ffffff;
  border-radius: 16rpx;
  padding: 24rpx;
  margin-bottom: 20rpx;
}
.req-main {
  flex: 1;
  margin-left: 20rpx;
  display: flex;
  flex-direction: column;
  min-width: 0;
}
.req-name {
  font-size: 30rpx;
  color: #333333;
  font-weight: 500;
}
.req-name-row {
  display: flex;
  align-items: center;
  min-width: 0;
}
.direction-tag {
  margin-left: 12rpx;
  flex-shrink: 0;
  font-size: 20rpx;
  padding: 2rpx 12rpx;
  border-radius: 999rpx;
}
.new-dot {
  margin-left: 12rpx;
  flex-shrink: 0;
  font-size: 20rpx;
  padding: 2rpx 10rpx;
  border-radius: 999rpx;
  background-color: #ff4d4f;
  color: #ffffff;
}
.tag-in {
  background-color: #ffe8cc;
  color: #ff9500;
}
.tag-out {
  background-color: #dce9ff;
  color: #007aff;
}
.req-message {
  margin-top: 6rpx;
  font-size: 24rpx;
  color: #999999;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.req-time {
  margin-top: 6rpx;
  font-size: 22rpx;
  color: #bbbbbb;
}

.req-actions {
  display: flex;
  align-items: center;
  flex-shrink: 0;
  margin-left: 16rpx;
  gap: 16rpx;
}
.action-btn {
  min-width: 120rpx;
  height: 64rpx;
  line-height: 64rpx;
  padding: 0 24rpx;
  margin: 0;
  font-size: 26rpx;
  border-radius: 999rpx;
}
.action-btn::after {
  border: none;
}
.action-btn.accept {
  background-color: #007aff;
  color: #ffffff;
}
.action-btn.reject {
  background-color: #ffffff;
  color: #666666;
  border: 1rpx solid #dddddd;
}
.req-status {
  font-size: 26rpx;
  color: #bbbbbb;
}
.status-out {
  color: #007aff;
}
</style>