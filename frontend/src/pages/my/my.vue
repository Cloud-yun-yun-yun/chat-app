<script setup>
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import Avatar from "../../components/avatar/avatar.vue";
import { getCurrentUser } from '../../api/bussiness.js'

const userInfo = ref(null)

// 进入页面时拉取用户信息并回显头像、昵称、手机号
const loadUser = async () => {
  try {
    userInfo.value = await getCurrentUser()
  } catch (e) {
    userInfo.value = null
  }
}

onShow(() => {
  loadUser()
})

const handleClick = () => {
  uni.navigateTo({
    url: "/pages/my/setting",
  })
}
</script>

<template>
  <view class="my-page">
    <view class="status-bar-placeholder"></view>

    <!-- 头部区域：左头像（对象存储回显），右文本 -->
    <view class="page-head" @click="handleClick">
      <avatar ring :user="userInfo" :size="120" />
      <view class="head-text">
        <text class="head-nickname">{{ userInfo?.nickname || '未设置昵称' }}</text>
        <text class="head-phone">{{ userInfo?.phone ? '电话：' + userInfo.phone : '' }}</text>
      </view>
    </view>

    <!-- 底部设置区 -->
    <view class="page-foot" @click="handleClick">
      <view class="setting-item">
        <!-- 左侧：图标 + 文字 -->
        <view class="setting-left" >
          <uni-icons type="gear" size="24" color="#333"></uni-icons>
          <text class="setting-text">设置</text>
        </view>
        <!-- 右侧：箭头 -->
        <uni-icons type="right" size="20" color="#c7c7cc"></uni-icons>
      </view>
    </view>
  </view>
</template>

<style scoped>
/* 页面整体背景 */
.my-page {
  min-height: 100vh;
  background-color: #f7f7f7;
  display: flex;
  flex-direction: column;
}

/* --- 头部区域 --- */
.page-head {
  background-color: #ffffff;
  padding: 50rpx 40rpx;
  display: flex;
  flex-direction: row;
  align-items: center;
  gap: 30rpx;
}

.head-text {
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 12rpx;
}

.head-nickname {
  font-size: 40rpx;
  font-weight: 600;
  color: #000000;
}

.head-phone {
  font-size: 28rpx;
  color: #888888;
}

/* --- 底部设置区域 --- */
.page-foot {
  background-color: #ffffff;
  margin-top: 20rpx;
  padding: 0 40rpx;
}

/* 设置列表项：改为两端对齐 */
.setting-item {
  display: flex;
  justify-content: space-between; /* 关键：两端对齐 */
  align-items: center;
  height: 100rpx;
  border-bottom: 1rpx solid #eeeeee;
}

/* 左侧内容容器：图标和文字水平排列 */
.setting-left {
  display: flex;
  align-items: center;
  gap: 20rpx;
}

/* 设置文字 */
.setting-text {
  font-size: 32rpx;
  color: #333333;
}
</style>