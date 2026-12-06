<script setup>
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import {
  createGroup,
  joinGroup,
  getMyGroups,
  listFriends,
  searchFriend,
  sendFriendRequest,
  removeFriend,
  getCurrentUser,
} from '../../api/bussiness.js'
import { onMessage, connect } from '../../utils/ws.js'

const showMenu = ref(false)
const activeTab = ref('chat') // chat=会话列表 / friends=好友列表
const messageList = ref([]) // 会话列表 [ { id, type: 'GROUP'|'USER', nickname, avatar, lastMessage, time } ]
const friendList = ref([]) // 好友列表 [ { friendId, nickname, avatar } ]
let unsubscribe = null
let wsSubscribed = false
let currentUserId = null

// ----- 添加好友弹层 -----
const addFriendVisible = ref(false)
const searchPhone = ref('')
const searching = ref(false)
const searchResult = ref(null) // FriendSearchVO
const applyMessage = ref('')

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

// 收到实时群聊消息：按 groupId 删除旧会话，用最新消息构造新项插入首位（置顶）
const applyRealtimeGroup = async (groupId, data) => {
  const index = messageList.value.findIndex(
      (item) => item.type === 'GROUP' && item.id === groupId
  )
  if (index === -1) {
    // 列表里还没有这个会话（比如刚加入的新群），直接重新拉取一次
    await loadAll()
    return
  }
  const old = messageList.value[index]
  messageList.value.splice(index, 1)
  messageList.value.unshift({
    type: 'GROUP',
    id: groupId,
    nickname: old.nickname,
    avatar: old.avatar || '',
    lastMessage: data.content,
    time: formatTime(data.createTime),
    unread: (old.unread || 0) + 1,
  })
  syncTabBadge()
}

// 收到实时私聊消息：找到/创建与好友的会话，用最新消息置顶
// 消息只推送给接收方，因此收到的必定是好友发来的消息，未读数累计 +1
const applyRealtimeUser = async (data) => {
  if (currentUserId == null) return
  const fromId = Number(data.fromUserId)
  const toId = Number(data.toUserId)
  const friendId = fromId === currentUserId ? toId : fromId
  const index = messageList.value.findIndex(
      (item) => item.type === 'USER' && Number(item.id) === Number(friendId)
  )
  if (index === -1) {
    await loadAll()
    return
  }
  const old = messageList.value[index]
  // 消息来自好友时，"我发出的最后一条消息"状态不受影响，原样保留
  const lastMsgStatus = fromId === currentUserId ? data.status : old.lastMsgStatus
  // 只有好友发来的消息才累计未读（自己发出的消息不会被推送回自己）
  const unread = fromId === currentUserId ? old.unread || 0 : (old.unread || 0) + 1
  messageList.value.splice(index, 1)
  messageList.value.unshift({
    type: 'USER',
    id: old.id,
    nickname: old.nickname,
    avatar: old.avatar || '',
    lastMessage: data.content,
    time: formatTime(data.createTime),
    lastMsgStatus,
    unread,
  })
  syncTabBadge()
}

// envelope: { type: 'CHAT', chatType: 'GROUP'|'USER', groupId | toUserId, data }
const applyNewMessage = async (raw) => {
  if (!raw) return
  if (raw.type === 'READ') {
    applyReadReceipt(raw)
    return
  }
  if (raw.type !== 'CHAT') return
  if (raw.chatType === 'GROUP') {
    if (raw.groupId == null || !raw.data || raw.data.content == null) return
    await applyRealtimeGroup(Number(raw.groupId), raw.data)
  } else if (raw.chatType === 'USER') {
    if (!raw.data || raw.data.content == null) return
    await applyRealtimeUser(raw.data)
  }
}

// 收到对方已读回执：更新对应会话"最后一条我的消息"为已读
const applyReadReceipt = (raw) => {
  if (currentUserId == null || raw.chatType !== 'USER' || !raw.data) return
  const fromId = Number(raw.data.fromUserId)
  const toId = Number(raw.data.toUserId)
  if (Number(raw.data.toUserId) !== currentUserId) return
  const friendId = fromId === currentUserId ? toId : fromId
  const item = messageList.value.find(
      (it) => it.type === 'USER' && Number(it.id) === Number(friendId)
  )
  if (item) item.lastMsgStatus = 'READED'
}

const bindRealtime = () => {
  if (wsSubscribed) return
  wsSubscribed = true
  unsubscribe = onMessage(applyNewMessage)
}

// 拉取会话列表：群聊会话 + 好友私聊会话混合，按最后消息时间倒序
const loadAll = async () => {
  const token = uni.getStorageSync('token')
  if (!token) {
    messageList.value = []
    friendList.value = []
    return
  }
  try {
    const user = await getCurrentUser()
    currentUserId = user ? user.id : null
  } catch (e) {
    currentUserId = null
  }
  const groups = await getMyGroups().catch(() => [])
  const friends = await listFriends().catch(() => [])

  const chatList = (groups || []).map((g) => ({
    type: 'GROUP',
    id: g.id,
    nickname: g.groupName,
    avatar: g.avatar || '',
    lastMessage: g.lastMessage || '',
    time: formatTime(g.lastMessageTime),
    sort: sortTime(g.lastMessageTime),
    unread: g.unreadCount || 0,
  }))
  chatList.push(...(friends || []).map((f) => ({
    type: 'USER',
    id: f.friendId,
    nickname: f.nickname,
    avatar: f.avatar || '',
    lastMessage: f.lastMessage || '',
    time: formatTime(f.lastMessageTime),
    sort: sortTime(f.lastMessageTime),
    lastMsgStatus: f.lastMessageStatus,
    unread: f.unreadCount || 0,
  })))
  chatList.sort((a, b) => b.sort - a.sort)
  messageList.value = chatList
  console.log(messageList.value)
  friendList.value = (friends || []).map((f) => ({
    friendId: f.friendId,
    nickname: f.nickname,
    avatar: f.avatar || '',
  }))
  syncTabBadge()
}

// 汇总当前会话列表所有未读数，同步到底部 tabBar「消息」角标
const syncTabBadge = () => {
  const total = messageList.value.reduce((sum, item) => sum + (item.unread || 0), 0)
  if (total > 0) {
    uni.setTabBarBadge({ index: 0, text: total > 99 ? '99+' : String(total) })
  } else {
    try { uni.removeTabBarBadge({ index: 0 }) } catch (e) { /* 无角标时忽略 */ }
  }
}

// 点击会话：私聊去 friendChat，群聊去 groupChat
const openChat = (item) => {
  // 进入会话即视为已读：本地清零，返回本页时由服务端已读接口保证持久一致
  item.unread = 0
  syncTabBadge()
  if (item.type === 'GROUP') {
    uni.navigateTo({
      url: `/pages/message/groupChat?groupId=${item.id}&groupName=${encodeURIComponent(item.nickname)}`,
    })
  } else {
    uni.navigateTo({
      url: `/pages/message/friendChat?friendId=${item.id}&friendName=${encodeURIComponent(item.nickname)}`,
    })
  }
}

const switchTab = (tab) => {
  activeTab.value = tab
  showMenu.value = false
}

const toggleMenu = () => {
  showMenu.value = !showMenu.value
}
const openMenu = () => {
  toggleMenu()
}

// ----- 好友相关 -----

// 添加朋友：打开弹层，输手机号搜索
const handleAddFriend = () => {
  showMenu.value = false
  searchPhone.value = ''
  searchResult.value = null
  applyMessage.value = ''
  addFriendVisible.value = true
}

// 搜索用户
const doSearchFriend = async () => {
  const phone = (searchPhone.value || '').trim()
  if (!/^1\d{10}$/.test(phone)) {
    uni.showToast({ title: '手机号格式不正确', icon: 'none' })
    return
  }
  if (searching.value) return
  searching.value = true
  try {
    searchResult.value = await searchFriend(phone)
  } catch (e) {
    searchResult.value = null
  } finally {
    searching.value = false
  }
}

// 发送好友申请
const doSendRequest = async () => {
  const phone = (searchPhone.value || '').trim()
  if (!searchResult.value || searchResult.value.isFriend || searchResult.value.requestSent) return
  try {
    await sendFriendRequest({ phone, message: (applyMessage.value || '').trim() })
    uni.showToast({ title: '好友申请已发送', icon: 'success' })
    addFriendVisible.value = false
  } catch (e) {
    // 错误提示已由 request 统一处理
  }
}

const closeAddFriend = () => {
  addFriendVisible.value = false
}

// 好友列表操作：进入私聊
const openFriendChat = (friend) => {
  uni.navigateTo({
    url: `/pages/message/friendChat?friendId=${friend.friendId}&friendName=${encodeURIComponent(friend.nickname)}`,
  })
}

// 删除好友
const deleteFriend = (friend) => {
  uni.showModal({
    title: '删除好友',
    content: `确定要删除好友「${friend.nickname}」吗？`,
    success: async (res) => {
      if (!res.confirm) return
      try {
        await removeFriend(friend.friendId)
        uni.showToast({ title: '已删除', icon: 'none' })
        loadAll()
      } catch (e) {
        // 错误提示已由 request 统一处理
      }
    },
  })
}

// ----- 群聊相关 -----

// 好友申请列表页面
const handleFriendRequest = () => {
  showMenu.value = false
  uni.navigateTo({ url: '/pages/message/friendRequest' })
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
        loadAll()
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
        loadAll()
      } catch (e) {
        // 错误提示已由 request 统一处理
      }
    },
  })
}

onShow(() => {
  connect()
  bindRealtime()
  loadAll()
})
</script>
<template>
  <view class="message-page">
    <!-- 头部：Tab 切换 + 右上角 + -->
    <view class="page-header">
      <view class="header-tabs">
        <view
            class="tab-item"
            :class="{ 'tab-active': activeTab === 'chat' }"
            @click="switchTab('chat')"
        >
          <text>聊天</text>
        </view>
        <view
            class="tab-item"
            :class="{ 'tab-active': activeTab === 'friends' }"
            @click="switchTab('friends')"
        >
          <text>好友</text>
        </view>
      </view>
      <uni-icons id="add-icon" type="plus" size="30" @click="openMenu"></uni-icons>
    </view>

    <!-- 会话列表 -->
    <scroll-view v-if="activeTab === 'chat'" class="page-body" scroll-y>
      <view v-if="messageList.length === 0" class="empty-tip">
        <text>暂无会话，点右上角 + 添加好友或新建群聊</text>
      </view>
      <view
          v-for="item in messageList"
          :key="item.type + '-' + item.id"
          class="page-content"
          @click="openChat(item)"
      >
        <avatar :user="item" :size="88" />

        <view class="message-main">
          <view class="nickname-row">
            <text class="message-nickname">{{ item.nickname }}</text>
            <view class="type-tag" :class="item.type === 'GROUP' ? 'tag-group' : 'tag-user'">
              <text>{{ item.type === 'GROUP' ? '群聊' : '私聊' }}</text>
            </view>
          </view>
          <view class="message-preview-row" v-if="item.lastMessage">
            <text class="message-last-message">{{ item.lastMessage }}</text>
            <text
                v-if="item.type === 'USER' && item.lastMsgStatus != null"
                class="message-status"
                :class="item.lastMsgStatus === 'READED' ? 'status-read' : 'status-unread'"
            >{{ item.lastMsgStatus === 'READED' ? '已读' : '未读' }}</text>
          </view>
        </view>

        <view class="message-side">
          <text class="message-time">{{ item.time }}</text>
          <view class="unread-badge" v-if="item.unread > 0">
            <text>{{ item.unread > 99 ? '99+' : item.unread }}</text>
          </view>
        </view>
      </view>
    </scroll-view>

    <!-- 好友列表 -->
    <scroll-view v-else class="page-body" scroll-y>
      <view v-if="friendList.length === 0" class="empty-tip">
        <text>暂无好友，点右上角 + 添加朋友</text>
      </view>
      <view
          v-for="friend in friendList"
          :key="friend.friendId"
          class="page-content friend-row"
      >
        <avatar :user="friend" :size="88" @click="openFriendChat(friend)" />

        <view class="message-main" @click="openFriendChat(friend)">
          <text class="message-nickname">{{ friend.nickname }}</text>
        </view>

        <view class="friend-actions">
          <view class="friend-btn chat-btn" @click="openFriendChat(friend)">发消息</view>
          <view class="friend-btn del-btn" @click="deleteFriend(friend)">删除</view>
        </view>
      </view>
    </scroll-view>

    <view v-if="showMenu" class="mask" @click="showMenu = false"></view>

    <!-- 菜单本体：绝对定位，直接在右上角 -->
    <view v-if="showMenu" class="popover-menu">
      <view class="menu-item" @click="handleAddFriend">
        <uni-icons type="personadd" size="20" color="#333"></uni-icons>
        <text class="menu-text">添加朋友</text>
      </view>
      <view class="menu-item" @click="handleFriendRequest">
        <uni-icons type="person-filled" size="20" color="#333"></uni-icons>
        <text class="menu-text">好友申请</text>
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

    <!-- 添加朋友弹层 -->
    <view v-if="addFriendVisible" class="add-friend-mask" @click="closeAddFriend">
      <view class="add-friend-panel" @click.stop>
        <view class="panel-title">添加朋友</view>
        <view class="search-row">
          <uni-easyinput
              class="custom-input"
              v-model="searchPhone"
              type="number"
              :maxlength="11"
              placeholder="请输入对方手机号"
          />
          <button class="search-btn" size="mini" :loading="searching" @click="doSearchFriend">搜索</button>
        </view>

        <template v-if="searchResult">
          <view class="search-result">
            <avatar :user="searchResult" :size="88" />
            <view class="search-main">
              <text class="search-name">{{ searchResult.nickname }}</text>
              <view class="search-status">
                <text v-if="searchResult.isSelf" class="status-text">这是你自己</text>
                <text v-else-if="searchResult.isFriend" class="status-text">你们已经是好友</text>
                <text v-else-if="searchResult.requestSent" class="status-text">已发送过申请，等待对方处理</text>
                <uni-easyinput
                    v-else
                    class="custom-input msg-input"
                    v-model="applyMessage"
                    maxlength="100"
                    placeholder="验证消息（可选）"
                />
              </view>
            </view>
          </view>
          <button
              v-if="!searchResult.isSelf && !searchResult.isFriend && !searchResult.requestSent"
              class="apply-btn"
              type="primary"
              @click="doSendRequest"
          >
            发送申请
          </button>
        </template>

        <view class="panel-buttons">
          <button class="panel-cancel" @click="closeAddFriend">关闭</button>
        </view>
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

.header-tabs {
  display: flex;
  align-items: center;
  gap: 40rpx;
}
.tab-item {
  padding: 10rpx 0;
  position: relative;
}
.tab-item text {
  font-size: 32rpx;
  color: #666666;
}
.tab-item.tab-active text {
  font-size: 34rpx;
  font-weight: bold;
  color: #007aff;
}
.tab-item.tab-active::after {
  content: '';
  position: absolute;
  left: 50%;
  transform: translateX(-50%);
  bottom: -4rpx;
  width: 40rpx;
  height: 6rpx;
  border-radius: 999rpx;
  background-color: #007aff;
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

.message-main {
  flex: 1;
  margin-left: 20rpx; /* 头像右侧间隔约10px */
  display: flex;
  flex-direction: column;
  justify-content: center;
  min-width: 0; /* 允许内部文字被截断，防止挤压日期 */
}

.nickname-row {
  display: flex;
  align-items: center;
  min-width: 0;
}
.message-nickname {
  font-size: 30rpx;
  color: #333333;
  font-weight: 500;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 320rpx;
}

.type-tag {
  margin-left: 12rpx;
  flex-shrink: 0;
  font-size: 20rpx;
  padding: 2rpx 12rpx;
  border-radius: 999rpx;
}
.tag-group {
  background-color: #f0f0f0;
  color: #666666;
}
.tag-user {
  background-color: #dce9ff;
  color: #007aff;
}

/* 预览行：左侧最新消息，右侧已读/未读标识 */
.message-preview-row {
  display: flex;
  align-items: center;
  margin-top: 8rpx;
  min-width: 0;
}
.message-last-message {
  flex-shrink: 1;
  min-width: 0;
  font-size: 26rpx;
  color: #999999;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.message-status {
  margin-left: 8rpx;
  flex-shrink: 0;
  font-size: 22rpx;
}
.message-status.status-read {
  color: #52c41a;
}
.message-status.status-unread {
  color: #999999;
}

/* 最右侧：时间 + 未读红点 */
.message-side {
  flex-shrink: 0;
  margin-left: 20rpx;
  display: flex;
  flex-direction: column;
  align-items: flex-end;
}
.message-time {
  font-size: 24rpx;
  color: #bbbbbb;
}
.unread-badge {
  margin-top: 10rpx;
  min-width: 36rpx;
  height: 36rpx;
  padding: 0 8rpx;
  border-radius: 999rpx;
  background-color: #ff3b30;
  display: flex;
  align-items: center;
  justify-content: center;
  box-sizing: border-box;
}
.unread-badge text {
  font-size: 22rpx;
  color: #ffffff;
  line-height: 36rpx;
}

/* 好友行 */
.friend-row {
  justify-content: flex-start;
}
.friend-actions {
  display: flex;
  align-items: center;
  gap: 16rpx;
  flex-shrink: 0;
  margin-left: 16rpx;
}
.friend-btn {
  font-size: 24rpx;
  padding: 8rpx 24rpx;
  border-radius: 999rpx;
}
.friend-btn.chat-btn {
  background-color: #007aff;
  color: #ffffff;
}
.friend-btn.del-btn {
  background-color: #ffffff;
  color: #ff3b30;
  border: 1rpx solid #ff3b30;
}

/* ---- 添加朋友弹层 ---- */
.add-friend-mask {
  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  bottom: 0;
  background-color: rgba(0, 0, 0, 0.5);
  z-index: 1000;
  display: flex;
  align-items: center;
  justify-content: center;
}
.add-friend-panel {
  width: 82%;
  background-color: #ffffff;
  border-radius: 24rpx;
  padding: 40rpx 36rpx 24rpx;
  box-sizing: border-box;
}
.panel-title {
  font-size: 34rpx;
  font-weight: bold;
  color: #333333;
  text-align: center;
  margin-bottom: 30rpx;
}
.search-row {
  display: flex;
  align-items: center;
  gap: 16rpx;
}
.search-row .custom-input {
  flex: 1;
}
.search-btn {
  flex-shrink: 0;
  margin: 0;
  background-color: #007aff;
  color: #ffffff;
  border-radius: 12rpx;
  height: 72rpx;
  line-height: 72rpx;
  padding: 0 32rpx;
  font-size: 28rpx;
}
.search-btn::after {
  border: none;
}

.search-result {
  display: flex;
  align-items: center;
  margin-top: 30rpx;
  padding: 24rpx;
  background-color: #f8f9fa;
  border-radius: 16rpx;
}
.search-main {
  flex: 1;
  margin-left: 20rpx;
  min-width: 0;
}
.search-name {
  font-size: 30rpx;
  color: #333333;
  font-weight: 500;
}
.search-status {
  margin-top: 8rpx;
}
.status-text {
  font-size: 26rpx;
  color: #999999;
}
.msg-input {
  margin-top: 8rpx;
}

.apply-btn {
  margin-top: 30rpx;
  height: 88rpx;
  line-height: 88rpx;
  border-radius: 16rpx;
  font-size: 32rpx;
  background: linear-gradient(90deg, #007aff, #338cff);
  border: none;
}

.panel-buttons {
  margin-top: 20rpx;
}
.panel-cancel {
  height: 88rpx;
  line-height: 88rpx;
  border-radius: 16rpx;
  font-size: 32rpx;
  background-color: #f5f6f8;
  color: #666666;
  border: none;
}
.panel-cancel::after {
  border: none;
}
</style>