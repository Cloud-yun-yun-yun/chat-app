<script setup>
import { ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { getGroupDetail, quitGroup, updateGroupNickname } from '../../api/bussiness.js'

const groupId = ref('')
const groupName = ref('群聊详情')
const detail = ref(null) // { id, groupName, groupOwner, inviteCode, createTime, myUserId, myNickname, myGroupNickname, members: [] }
const loading = ref(false)

// 修改群昵称弹层
const nicknameVisible = ref(false)
const nicknameInput = ref('')

const isOwner = () =>
  detail.value && detail.value.myUserId === detail.value.groupOwner

const loadDetail = async () => {
  loading.value = true
  try {
    detail.value = (await getGroupDetail(groupId.value)) || null
    if (detail.value && detail.value.groupName) {
      groupName.value = detail.value.groupName
    }
  } catch (e) {
    // 错误提示已由 request 统一处理
  } finally {
    loading.value = false
  }
}

// 打开修改群昵称弹层，预填当前群昵称
const openNicknameEditor = () => {
  if (!detail.value) return
  nicknameInput.value = detail.value.myGroupNickname || ''
  nicknameVisible.value = true
}

// 保存群昵称
const saveNickname = async () => {
  const nickname = (nicknameInput.value || '').trim()
  if (!nickname) {
    uni.showToast({ title: '群昵称不能为空', icon: 'none' })
    return
  }
  const current = detail.value && detail.value.myGroupNickname
  if (nickname === current) {
    nicknameVisible.value = false
    return
  }
  try {
    await updateGroupNickname(groupId.value, nickname)
    uni.showToast({ title: '群昵称已修改', icon: 'success' })
    nicknameVisible.value = false
    loadDetail()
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

// 复制邀请码
const copyInviteCode = () => {
  if (!detail.value || !detail.value.inviteCode) return
  uni.setClipboardData({
    data: String(detail.value.inviteCode),
    success: () => uni.showToast({ title: '邀请码已复制', icon: 'success' }),
  })
}

// 退出 / 解散群聊。群主退群会直接解散群聊
const handleQuitGroup = () => {
  const isMyGroup = isOwner()
  uni.showModal({
    title: isMyGroup ? '解散群聊' : '退出群聊',
    content: isMyGroup
      ? '解散后聊天记录将全部清空，且不可恢复，确定解散吗？'
      : '确定要退出该群聊吗？',
    success: async (res) => {
      if (!res.confirm) return
      try {
        await quitGroup(groupId.value)
        uni.showToast({ title: isMyGroup ? '群聊已解散' : '已退出群聊', icon: 'success' })
        // 回到消息列表，message 页 onShow 会自动刷新
        uni.switchTab({ url: '/pages/message/message' })
      } catch (e) {
        // 错误提示已由 request 统一处理
      }
    },
  })
}

// 点击成员：非自己 且 是好友场景下可以发起私聊（这里不做限制，直接进入好友聊天，由后端校验好友关系）
// 简单起见仅展示信息，不跳转
onLoad((query) => {
  groupId.value = query.groupId || ''
  if (query.groupName) {
    groupName.value = decodeURIComponent(query.groupName)
  }
  loadDetail()
})
</script>

<template>
  <view class="group-detail-page">
    <view class="detail-header">
      <view class="header-left" @click="goBack">
        <uni-icons type="left" size="30"></uni-icons>
      </view>
      <view class="header-center">
        <text>{{ groupName }}</text>
      </view>
      <view class="header-right"></view>
    </view>

    <view v-if="loading" class="loading-tip">
      <text>加载中...</text>
    </view>

    <template v-else-if="detail">
      <scroll-view class="detail-body" scroll-y>
        <!-- 群信息卡片 -->
        <view class="card info-card">
          <view class="info-row">
            <text class="info-label">群名称</text>
            <text class="info-value">{{ detail.groupName }}</text>
          </view>
          <view class="info-row">
            <text class="info-label">我的昵称</text>
            <view class="nickname-wrap">
              <text class="info-value">{{ detail.myGroupNickname || '未设置' }}</text>
              <text class="copy-btn" @click="openNicknameEditor">修改</text>
            </view>
          </view>
          <view class="info-row">
            <text class="info-label">成员数量</text>
            <text class="info-value">{{ detail.members.length }} 人</text>
          </view>
          <view class="info-row">
            <text class="info-label">邀请码</text>
            <view class="invite-code-wrap">
              <text class="info-value invite-code">{{ detail.inviteCode }}</text>
              <text class="copy-btn" @click="copyInviteCode">复制</text>
            </view>
          </view>
        </view>

        <!-- 群成员列表 -->
        <view class="card member-card">
          <view class="member-title">
            <text>群成员（{{ detail.members.length }}）</text>
          </view>
          <view class="member-list">
            <view
                v-for="member in detail.members"
                :key="member.userId"
                class="member-item"
            >
              <view class="member-avatar">
                <image
                    v-if="member.avatar"
                    class="avatar-img"
                    :src="member.avatar"
                    mode="aspectFill"
                />
                <text v-else class="avatar-text">{{ (member.nickname || '?')[0] }}</text>
              </view>
              <view class="member-nickname-wrap">
                <text class="member-nickname">{{ member.groupNickname || member.nickname }}</text>
                <text v-if="member.me" class="badge badge-me">我</text>
                <text v-if="member.owner" class="badge badge-owner">群主</text>
              </view>
            </view>
          </view>
        </view>

        <!-- 退出/解散按钮 -->
        <view class="quit-area">
          <button class="quit-btn" :class="{ 'dissolve-btn': isOwner() }" @click="handleQuitGroup">
            {{ isOwner() ? '解散群聊' : '退出群聊' }}
          </button>
        </view>
      </scroll-view>
    </template>

    <view v-else class="empty-tip">
      <text>群聊不存在或已解散</text>
    </view>

    <!-- 修改群昵称弹层 -->
    <view v-if="nicknameVisible" class="nickname-mask" @click="nicknameVisible = false">
      <view class="nickname-panel" @click.stop>
        <view class="panel-title">修改群昵称</view>
        <uni-easyinput
            class="custom-input"
            v-model="nicknameInput"
            :maxlength="50"
            placeholder="请输入群昵称"
        />
        <view class="panel-buttons">
          <button class="panel-btn cancel-btn" @click="nicknameVisible = false">取消</button>
          <button class="panel-btn save-btn" @click="saveNickname">保存</button>
        </view>
      </view>
    </view>
  </view>
</template>

<style scoped>
.group-detail-page {
  background-color: #f8f8f8;
  height: 100vh;
  display: flex;
  flex-direction: column;
  position: relative;
  overflow: hidden;
}

.detail-header {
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

.detail-body {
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

.card {
  background-color: #ffffff;
  border-radius: 16rpx;
  padding: 10rpx 30rpx;
  margin-bottom: 20rpx;
}

.info-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  min-height: 100rpx;
  border-bottom: 1rpx solid #f0f0f0;
}
.info-row:last-child {
  border-bottom: none;
}
.info-label {
  font-size: 30rpx;
  color: #666666;
  flex-shrink: 0;
}
.info-value {
  font-size: 30rpx;
  color: #333333;
  max-width: 60%;
  text-align: right;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.invite-code-wrap {
  display: flex;
  align-items: center;
}
.nickname-wrap {
  display: flex;
  align-items: center;
}
.invite-code {
  font-weight: bold;
  letter-spacing: 2rpx;
}
.copy-btn {
  margin-left: 16rpx;
  padding: 4rpx 20rpx;
  background-color: #007aff;
  color: #ffffff;
  font-size: 24rpx;
  border-radius: 999rpx;
}

.member-card {
  padding: 24rpx 30rpx;
}
.member-title {
  font-size: 30rpx;
  font-weight: bold;
  color: #333333;
  margin-bottom: 20rpx;
}
.member-list {
  display: flex;
  flex-direction: column;
}
.member-item {
  display: flex;
  align-items: center;
  padding: 14rpx 0;
}
.member-avatar {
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
  font-size: 32rpx;
  color: #007aff;
  font-weight: bold;
}
.member-nickname-wrap {
  margin-left: 20rpx;
  display: flex;
  align-items: center;
  min-width: 0;
}
.member-nickname {
  font-size: 30rpx;
  color: #333333;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
  max-width: 300rpx;
}
.badge {
  font-size: 20rpx;
  padding: 2rpx 12rpx;
  border-radius: 999rpx;
  margin-left: 12rpx;
  flex-shrink: 0;
}
.badge-me {
  background-color: #dce9ff;
  color: #007aff;
}
.badge-owner {
  background-color: #ffe8cc;
  color: #ff9500;
}

.quit-area {
  padding: 40rpx 0 60rpx;
}
.quit-btn {
  height: 88rpx;
  line-height: 88rpx;
  border-radius: 16rpx;
  background-color: #ffffff;
  color: #ff3b30;
  border: 1rpx solid #ff3b30;
  font-size: 32rpx;
}
.quit-btn::after {
  border: none;
}
.dissolve-btn {
  background-color: #ff3b30;
  color: #ffffff;
  border: none;
}

/* ---- 修改群昵称弹层 ---- */
.nickname-mask {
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
.nickname-panel {
  width: 82%;
  background-color: #ffffff;
  border-radius: 24rpx;
  padding: 40rpx 36rpx 30rpx;
  box-sizing: border-box;
}
.panel-title {
  font-size: 34rpx;
  font-weight: bold;
  color: #333333;
  text-align: center;
  margin-bottom: 30rpx;
}
.panel-buttons {
  display: flex;
  justify-content: space-between;
  gap: 24rpx;
  margin-top: 40rpx;
}
.panel-btn {
  flex: 1;
  height: 80rpx;
  line-height: 80rpx;
  margin: 0;
  border-radius: 16rpx;
  font-size: 30rpx;
}
.panel-btn::after {
  border: none;
}
.cancel-btn {
  background-color: #f0f0f0;
  color: #666666;
}
.save-btn {
  background-color: #007aff;
  color: #ffffff;
}
</style>