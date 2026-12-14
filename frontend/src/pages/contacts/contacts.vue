<script setup>
import { ref, computed } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { pinyin } from 'pinyin-pro'
import { listFriends, searchFriend, sendFriendRequest } from '../../api/bussiness.js'
import { useMessageStore } from '../../stores/message.js'

const messageStore = useMessageStore()
const friendList = ref([]) // [{ friendId, nickname, avatar }]

// ----- 添加好友弹层 -----
const addFriendVisible = ref(false)
const searchPhone = ref('')
const searching = ref(false)
const searchResult = ref(null) // FriendSearchVO
const applyMessage = ref('')

// 添加朋友：打开弹层，输手机号搜索
const handleAddFriend = () => {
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

// 昵称首字母：英文直接取首个字母；中文取拼音首字母；其他字符归入 '#' 分组
const getInitial = (name) => {
  if (!name || !name.trim()) return '#'
  const first = name.trim().charAt(0)
  if (/[A-Za-z]/.test(first)) return first.toUpperCase()
  if (/[\u4e00-\u9fa5]/.test(first)) {
    const py = pinyin(first, { pattern: 'first', toneType: 'none' })
    const ch = (py || '').charAt(0)
    return /[A-Za-z]/.test(ch) ? ch.toUpperCase() : '#'
  }
  return '#'
}

// 拼音排序键：昵称转无音调拼音数组后拼接
const getSortKey = (name) => {
  const py = pinyin(name, { toneType: 'none', type: 'array' })
  return py.join('').toLowerCase()
}

// 好友按首字母分组（A-Z 排序，'#' 兜底放最后），组内按拼音排序
const friendGroups = computed(() => {
  const map = {}
  for (const f of friendList.value) {
    const letter = getInitial(f.nickname)
    if (!map[letter]) map[letter] = []
    map[letter].push(f)
  }
  for (const k of Object.keys(map)) {
    map[k].sort((a, b) => {
      const x = getSortKey(a.nickname)
      const y = getSortKey(b.nickname)
      return x < y ? -1 : x > y ? 1 : 0
    })
  }
  return Object.keys(map)
      .sort((a, b) => {
        const na = a === '#' ? 1 : 0
        const nb = b === '#' ? 1 : 0
        if (na !== nb) return na - nb
        return a < b ? -1 : 1
      })
      .map((letter) => ({ letter, friends: map[letter] }))
})

// 新的朋友：进入好友申请页
const goFriendRequest = () => {
  uni.navigateTo({ url: '/pages/message/friendRequest' })
}

// 点击好友：进入私聊
const openFriendChat = (friend) => {
  uni.navigateTo({
    url: `/pages/message/friendChat?friendId=${friend.friendId}&friendName=${encodeURIComponent(friend.nickname)}`,
  })
}

const loadFriends = async () => {
  try {
    friendList.value = (await listFriends()) || []
  } catch (e) {
    // 错误提示已由 request 统一处理
  }
}

onShow(() => {
  loadFriends()
  // 进入通讯录时同步好友申请未读数（含 tabBar 角标）
  messageStore.loadFriendRequestUnread()
})
</script>

<template>
  <view class="contacts-page">
    <view class="status-bar-placeholder"></view>

    <!-- 头部：标题 + 添加 -->
    <view class="page-header">
      <text class="header-title">通讯录</text>
      <uni-icons type="personadd" size="30" @click="handleAddFriend"></uni-icons>
    </view>

    <!-- 好友列表 -->
    <scroll-view class="page-body" scroll-y>
      <!-- 新的朋友 -->
      <view class="contact-row new-friend" @click="goFriendRequest">
        <view class="new-friend-icon">
          <uni-icons type="personadd" size="24" color="#ffffff"></uni-icons>
        </view>
        <text class="contact-name">新的朋友</text>
        <view v-if="messageStore.friendRequestUnread > 0" class="new-friend-reddot"></view>
      </view>

      <view v-if="friendGroups.length === 0" class="empty-tip">
        <text>暂无好友</text>
      </view>

      <template v-for="group in friendGroups" :key="'g-' + group.letter">
        <view class="letter-label">{{ group.letter }}</view>
        <view
            v-for="friend in group.friends"
            :key="friend.friendId"
            class="contact-row"
            @click="openFriendChat(friend)"
        >
          <avatar :user="friend" :size="70" />
          <text class="contact-name">{{ friend.nickname }}</text>
        </view>
      </template>
    </scroll-view>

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

<style scoped>
.contacts-page {
  background-color: #f8f8f8;
  height: 100vh;
  position: relative;
  overflow: hidden;
}

.page-header {
  position: fixed;
  top: var(--status-bar-height);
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

.header-title {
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

.page-body {
  height: calc(100vh - 50px - var(--status-bar-height));
  margin-top: 50px; /* 占位块已让出状态栏，这里只需再让出 fixed 头部的高度 */
  background-color: #f8f8f8;
  overflow-y: auto;
}

/* 新的朋友入口 */
.new-friend {
  background-color: #ffffff;
}
.new-friend-icon {
  width: 56rpx;
  height: 56rpx;
  border-radius: 12rpx;
  background-color: #fa9d3b;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

/* 每一条联系人 */
.contact-row {
  display: flex;
  align-items: center;
  padding: 24rpx 30rpx;
  background-color: #ffffff;
  border-bottom: 1rpx solid #e8e8e8;
}
.contact-name {
  margin-left: 20rpx;
  font-size: 30rpx;
  color: #333333;
  font-weight: 500;
}

/* 新的朋友未读红点 */
.new-friend-reddot {
  width: 18rpx;
  height: 18rpx;
  border-radius: 50%;
  background-color: #ff3b30;
  margin-left: 12rpx;
  flex-shrink: 0;
}

/* 分组标签 */
.letter-label {
  padding: 8rpx 22rpx;
  background-color: #f0f0f0;
  font-size: 24rpx;
  color: #888888;
}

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