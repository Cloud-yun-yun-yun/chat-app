<script setup>
import { ref, computed } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { pinyin } from 'pinyin-pro'
import { listFriends } from '../../api/bussiness.js'

const friendList = ref([]) // [{ friendId, nickname, avatar }]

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
})
</script>

<template>
  <view class="contacts-page">
    <!-- 头部：标题 + 添加 -->
    <view class="page-header">
      <text class="header-title">通讯录</text>
      <uni-icons type="personadd" size="30" @click="goFriendRequest"></uni-icons>
    </view>

    <!-- 好友列表 -->
    <scroll-view class="page-body" scroll-y>
      <!-- 新的朋友 -->
      <view class="contact-row new-friend" @click="goFriendRequest">
        <view class="new-friend-icon">
          <uni-icons type="personadd" size="24" color="#ffffff"></uni-icons>
        </view>
        <text class="contact-name">新的朋友</text>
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
  height: calc(100vh - 50px);
  margin-top: 50px;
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
</style>