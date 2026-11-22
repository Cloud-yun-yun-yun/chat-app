<template>
  <view class="page">
    <view class="header">实验室</view>
    <view class="tool-card">
      <view class="tool-icon">👥</view>
      <view class="tool-info">
        <view class="tool-title">群聊管理</view>
        <view class="tool-desc">创建群聊、通过邀请码加入群聊</view>
      </view>
    </view>
  </view>
</template>

<script setup>
// 群聊管理：createGroup / joinGroup / quitGroup / deleteGroup
// 已在 api/bussiness.js 中封装，示例：
// import { createGroup } from '../../api/bussiness.js'
// createGroup('群名').then((group) => { ... })
</script>

<style>
.page {
  min-height: 100vh;
  background-color: #f8f8f8;
  padding: 20rpx;
  box-sizing: border-box;
}

.header {
  font-size: 40rpx;
  font-weight: bold;
  padding: 10rpx 10rpx 30rpx 10rpx;
}

.tool-card {
  display: flex;
  align-items: center;
  background-color: #ffffff;
  border-radius: 12rpx;
  padding: 24rpx;
}

.tool-icon {
  font-size: 56rpx;
  margin-right: 24rpx;
}

.tool-title {
  font-size: 32rpx;
  font-weight: bold;
}

.tool-desc {
  font-size: 26rpx;
  color: #999;
  margin-top: 8rpx;
}
</style>