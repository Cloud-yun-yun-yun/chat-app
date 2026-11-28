<script setup>
defineProps({
  // 归一化后的消息对象：{ mine, avatar, nickname, content, time }
  msg: { type: Object, required: true },
  // 左侧（对方）气泡上方是否显示昵称：群聊显示，私聊不显示
  showNickname: { type: Boolean, default: true },
})
</script>

<template>
  <view class="msg-row" :class="msg.mine ? 'msg-row-right' : 'msg-row-left'">
    <avatar :avatar="msg.avatar" :nickname="msg.nickname" :size="76" />
    <view class="msg-main">
      <text v-if="!msg.mine && showNickname" class="msg-nickname">{{ msg.nickname }}</text>
      <view class="msg-bubble" :class="msg.mine ? 'bubble-mine' : 'bubble-other'">
        <text class="msg-content">{{ msg.content }}</text>
      </view>
      <text class="msg-time">{{ msg.time }}</text>
    </view>
  </view>
</template>

<style scoped>
.msg-row {
  display: flex;
  align-items: flex-start;
  margin-bottom: 20rpx;
}
/* 我方消息：头像靠右、气泡在头像左侧（微信风格） */
.msg-row-right {
  flex-direction: row-reverse;
  justify-content: flex-start;
}
/* 对方消息：整行靠左，头像在最左、气泡在头像右侧 */
.msg-row-left {
  justify-content: flex-start;
}
.msg-main {
  display: flex;
  flex-direction: column;
  max-width: 70%;
  margin: 0 16rpx;
}
.msg-row-right .msg-main {
  align-items: flex-end;
}
.msg-nickname {
  font-size: 22rpx;
  color: #999999;
  margin-bottom: 6rpx;
}
.msg-bubble {
  border-radius: 12rpx;
  padding: 16rpx 20rpx;
}
.bubble-mine {
  background-color: #007aff;
}
.bubble-other {
  background-color: #ffffff;
  border: 1rpx solid #eeeeee;
}
.msg-content {
  font-size: 30rpx;
  color: #333333;
  word-break: break-all;
}
.bubble-mine .msg-content {
  color: #ffffff;
}
.msg-time {
  font-size: 22rpx;
  color: #bbbbbb;
  margin-top: 6rpx;
}
.msg-row-right .msg-time {
  align-self: flex-end;
  text-align: right;
}
</style>