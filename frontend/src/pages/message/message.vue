<template>
  <view class="page">
    <view class="header">消息</view>
    <view v-if="groupList.length === 0" class="empty">
      <text>暂无群聊，去群聊创建或加入一个吧</text>
    </view>
    <view v-else class="list">
      <view class="list-item" v-for="group in groupList" :key="group.id">
        <view class="list-item-name">{{ group.groupName }}</view>
        <view class="list-item-msg">{{ group.lastMessage || '暂无消息' }}</view>
      </view>
    </view>
  </view>
</template>

<script setup>
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { getMyGroups } from '../../api/bussiness.js'

const groupList = ref([])

onShow(() => {
  getMyGroups()
    .then((list) => {
      groupList.value = list || []
    })
    .catch(() => {
      groupList.value = []
    })
})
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

.empty {
  text-align: center;
  color: #999;
  margin-top: 200rpx;
  font-size: 28rpx;
}

.list-item {
  display: flex;
  flex-direction: column;
  background-color: #ffffff;
  border-radius: 12rpx;
  padding: 24rpx;
  margin-bottom: 20rpx;
}

.list-item-name {
  font-size: 32rpx;
  font-weight: bold;
}

.list-item-msg {
  font-size: 26rpx;
  color: #999;
  margin-top: 8rpx;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
</style>