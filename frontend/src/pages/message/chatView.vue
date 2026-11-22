<script setup>
import { ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'

const groupId = ref('')
const groupName = ref('')

onLoad((query) => {
  groupId.value = query.groupId || ''
  groupName.value = decodeURIComponent(query.groupName || '群聊')
})
const goBack = () => {
  if (getCurrentPages().length <= 1) {
    uni.switchTab({ url: '/pages/message/message' })
    return
  }
  uni.navigateBack()
}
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
        <uni-icons type="bars" size="30"></uni-icons>
      </view>
    </view>

    <!-- 中间消息滚动区 -->
    <view class="chat-view-body">
      <!-- 这里放你的消息列表，超出会自动滚动 -->
    </view>

    <view class="chat-view-foot">
      <!-- 底部输入框等 -->
      <uni-easyinput
          class="custom-input"
          maxlength="100"
          placeholder="请输入信息"
      />
      <uni-icons type="plus" class="custom-icon" size="30"></uni-icons>
    </view>
  </view>
</template>

<style scoped>
.chat-view-page {
  background-color: #f8f8f8;
  /* 关键点 1：必须使用固定高度 100vh，不能用 min-height */
  height: 100vh;
  display: flex;
  flex-direction: column;
  position: relative;
  /* 防止整个页面出现滚动条 */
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
  /* 防止头部被压缩 */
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
  /* 关键点 2：占据剩余的所有空间 */
  flex: 1;
  /* 关键点 3：内容超出时内部滚动，不撑开父元素 */
  overflow-y: auto;
  /* 关键点 4：允许 flex 子项缩小，否则内容多时会把底部顶出去 */
  min-height: 0;
  /* 为了美观可以加点内边距 */
  padding: 10px;
}

.chat-view-foot {
  height: 60px;
  background-color: #ffffff;
  /* 防止底部被压缩 */
  flex-shrink: 0;
  /* 可选：加个上边框区分 */
  border-top: 1px solid #eeeeee;
  box-sizing: border-box;
  padding:5px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap:15px;
}
.custom-input{

}
</style>