<script setup>
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { createGroup, joinGroup, getMyGroups } from '../../api/bussiness.js'
import { onMessage, connect } from '../../utils/ws.js'

const showMenu = ref(false)
const messageList = ref([])
let unsubscribe = null
let wsSubscribed = false

const pad = (n) => (n < 10 ? '0' + n : '' + n)

// 时间格式化：今天显示 时:分，昨天显示“昨天”，今年显示 M月D日，更早显示 年/月/日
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

// 收到实时群聊消息：按 groupId 删除旧会话，用最新消息构造新项插入首位（置顶）
// envelope: { type: 'CHAT', chatType: 'GROUP', groupId, data: GroupMessage }
const applyNewMessage = async (raw) => {
  if (!raw || raw.type !== 'CHAT' || raw.chatType !== 'GROUP') return
  const groupId = raw.groupId
  const data = raw.data // GroupMessage: id, groupId, senderId, senderName, content, createTime
  if (groupId == null || !data || data.content == null) return

  const index = messageList.value.findIndex((item) => item.id === groupId)
  if (index === -1) {
    // 列表里还没有这个会话（比如刚加入的新群），直接重新拉取一次列表
    await loadGroups()
    return
  }
  const old = messageList.value[index]
  messageList.value.splice(index, 1)
  messageList.value.unshift({
    id: groupId,
    nickname: old.nickname,
    avatar: old.avatar || '',
    lastMessage: data.content,
    time: formatTime(data.createTime),
  })
}

const bindRealtime = () => {
  if (wsSubscribed) return
  wsSubscribed = true
  unsubscribe = onMessage(applyNewMessage)
}

// 拉取我的群聊列表：展示 群名 + 最后一条消息 + 时间
const loadGroups = async () => {
  const token = uni.getStorageSync('token')
  if (!token) {
    messageList.value = []
    return
  }
  try {
    const groups = await getMyGroups()
    messageList.value = (groups || []).map((g) => ({
      id: g.id,
      nickname: g.groupName,
      avatar: g.avatar || '',
      lastMessage: g.lastMessage || '',
      time: formatTime(g.lastMessageTime),
    }))
  } catch (e) {
    // 错误提示已由 request 统一处理
  }
}

// 点击会话：跳转到群聊视图，并携带群 id 和群名称
const openChat = (item) => {
  uni.navigateTo({
    url: `/pages/message/chatView?groupId=${item.id}&groupName=${encodeURIComponent(item.nickname)}`,
  })
}

const toggleMenu = () => {
  showMenu.value = !showMenu.value
}
const openMenu = () => {
  toggleMenu()
}

// 添加朋友：当前只做群聊，先占位
const handleAddFriend = () => {
  showMenu.value = false
  uni.showToast({ title: '好友功能暂未开放', icon: 'none' })
}

// 加入群聊：输入邀请码后调用接口并刷新列表
const handleJoinGroup = () => {
  showMenu.value = false
  uni.showModal({
    title: '加入群聊',
    editable: true,
    placeholderText: '请输入8位邀请码',
    success: async (res) => {
      if (!res.confirm) return
      const inviteCode = (res.content || '').trim()
      if (!inviteCode) {
        uni.showToast({ title: '邀请码不能为空', icon: 'none' })
        return
      }
      try {
        await joinGroup(inviteCode)
        uni.showToast({ title: '加入成功', icon: 'success' })
        loadGroups()
      } catch (e) {
        // 错误提示已由 request 统一处理
      }
    },
  })
}

// 新建群聊：输入群名后调用接口并刷新列表
const handleCreateGroup = () => {
  showMenu.value = false
  uni.showModal({
    title: '新建群聊',
    editable: true,
    placeholderText: '请输入群聊名称',
    success: async (res) => {
      if (!res.confirm) return
      const groupName = (res.content || '').trim()
      if (!groupName) {
        uni.showToast({ title: '群聊名称不能为空', icon: 'none' })
        return
      }
      try {
        await createGroup(groupName)
        uni.showToast({ title: '创建成功', icon: 'success' })
        loadGroups()
      } catch (e) {
        // 错误提示已由 request 统一处理
      }
    },
  })
}

onShow(() => {
  // 页面每次展示时确保连接存在：本地已有 token 直接进入本页、或在其他页面登录后跳转过来，都会在此补建/复用连接
  connect()
  bindRealtime()
  loadGroups()
})
</script>
<template>
  <view class="message-page">
    <view class="page-header">
      <text>信息</text>
      <!-- 给图标加上点击事件，并加个 id 方便稍后定位 -->
      <uni-icons id="add-icon" type="plus" size="30" @click="openMenu"></uni-icons>
    </view>

    <view class="page-body">
      <view
          v-if="messageList.length === 0"
          class="empty-tip"
      >
        <text>暂无群聊，点击右上角 + 新建或加入群聊</text>
      </view>
      <view
          v-for="item in messageList"
          :key="item.id"
          class="page-content"
          @click="openChat(item)"
      >
        <!-- 最左侧：头像 -->
        <view class="message-avatar">
          <image
              v-if="item.avatar"
              class="avatar-img"
              :src="item.avatar"
              mode="aspectFill"
          />
          <text v-else class="avatar-text">{{ item.nickname[0] }}</text>
        </view>

        <!-- 中间：昵称 + 最新消息 -->
        <view class="message-main">
          <text class="message-nickname">{{ item.nickname }}</text>
          <text class="message-last-message" v-if="item.lastMessage">{{ item.lastMessage }}</text>
        </view>

        <!-- 最右侧：日期 -->
        <text class="message-time">{{ item.time }}</text>
      </view>
    </view>

    <view v-if="showMenu" class="mask" @click="showMenu = false"></view>

    <!-- 菜单本体：绝对定位，直接在右上角 -->
    <view v-if="showMenu" class="popover-menu">
      <view class="menu-item" @click="handleAddFriend">
        <uni-icons type="personadd" size="20" color="#333"></uni-icons>
        <text class="menu-text">添加朋友</text>
      </view>
      <view class="menu-item" @click="handleJoinGroup">
        <uni-icons type="staff" size="20" color="#333"></uni-icons>
        <text class="menu-text">加入群聊</text>
      </view>
      <view class="menu-item" @click="handleCreateGroup">
        <uni-icons type="redo" size="20" color="#333"></uni-icons>
        <text class="menu-text">新建群聊</text>
      </view>
    </view>
  </view>
</template>

<style>
.message-page {
  background-color: #f8f8f8;
  height: 100vh;
  position: relative; /* 保证菜单基于这个页面定位 */
  overflow: hidden; /* 页面本身不滚动，滚动只发生在 page-body 内部 */
}

.page-header {
  position: fixed; /* 钉在视口顶部，脱离文档流，页面滚动也不再跟着动 */
  top: 0;
  left: 0;
  right: 0;
  height: 50px;
  background-color: #ffffff;
  display: flex;
  align-items: center;
  justify-content: center;
  border-bottom: 1px solid #eeeeee;
  z-index: 100;
}

.page-header text {
  font-size: 34rpx;
  font-weight: bold;
  color: #333333;
}

.page-header .uni-icons {
  position: absolute;
  right: 30rpx;
  top: 50%;
  transform: translateY(-50%);
  color: #333333;
}
/* ---- 消息列表 ---- */
.page-body {
  height: calc(100vh - 50px); /* 整屏减去 fixed 头部的高度，正好占满剩余空间 */
  margin-top: 50px; /* 顶部让出 fixed 头部的高度 */
  background-color: #f8f8f8;
  overflow-y: auto; /* 列表区域内部滚动 */
}

/* 遮罩层：透明，铺满全屏，点它关闭菜单 */
.mask {
  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  bottom: 0;
  z-index: 98; /* 比菜单低一层，比页面高 */
  background-color: transparent; /* 透明，不要黑底 */
}

/* 菜单本体 */
.popover-menu {
  position: absolute;
  top: 50px; /* 贴着头部的底部出现 */
  right: 15px; /* 贴着右边 */
  z-index: 99; /* 在遮罩之上 */

  /* 关键：宽度由内容决定 */
  width: max-content;

  background-color: #ffffff;
  border-radius: 12rpx;
  box-shadow: 0 4rpx 20rpx rgba(0, 0, 0, 0.15);
  padding: 10rpx 0;
}

/* 菜单项 */
.menu-item {
  display: flex;
  align-items: center;
  padding: 24rpx 40rpx 24rpx 30rpx; /* 右内边距稍微大点 */
  transition: background-color 0.2s;
}

.menu-item:active {
  background-color: #f5f5f5;
}

.menu-text {
  margin-left: 20rpx;
  font-size: 30rpx;
  color: #333333;
  white-space: nowrap; /* 文字强制不换行，保证宽度就是文字+图标的宽度 */
}

/* 空列表提示 */
.empty-tip {
  padding: 120rpx 0;
  display: flex;
  align-items: center;
  justify-content: center;
}

.empty-tip text {
  font-size: 28rpx;
  color: #999999;
}

/* 每一条记录 */
.page-content {
  display: flex;
  align-items: center;
  padding: 24rpx 30rpx;
  background-color: #ffffff;
  border-bottom: 1rpx solid #e8e8e8; /* 上下的细分割线 */
}

/* 头像：圆形 */
.message-avatar {
  width: 88rpx;
  height: 88rpx;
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
  font-size: 34rpx;
  color: #007aff;
  font-weight: bold;
}

/* 中间：昵称 + 最新消息，间隔 10px */
.message-main {
  flex: 1;
  margin-left: 20rpx; /* 头像右侧间隔约10px */
  display: flex;
  flex-direction: column;
  justify-content: center;
  min-width: 0; /* 允许内部文字被截断，防止挤压日期 */
}

.message-nickname {
  font-size: 30rpx;
  color: #333333;
  font-weight: 500;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.message-last-message {
  margin-top: 8rpx;
  font-size: 26rpx;
  color: #999999;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/* 最右侧：日期 */
.message-time {
  flex-shrink: 0;
  margin-left: 20rpx;
  font-size: 24rpx;
  color: #bbbbbb;
}
</style>