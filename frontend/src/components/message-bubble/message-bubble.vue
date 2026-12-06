<script setup>
import { ref, computed, watch } from 'vue'
import { playAudio, subscribePlayState } from '../../utils/recorder.js'

const props = defineProps({
  // 归一化后的消息对象：{ mine, avatar, nickname, content, msgType, audio, audioDuration, time, status, readCount }
  msg: { type: Object, required: true },
  // 左侧（对方）气泡上方是否显示昵称：群聊显示，私聊不显示
  showNickname: { type: Boolean, default: true },
  // 我方最新一条消息的状态标签：'已读' / '已送达'，空字符串则不展示
  statusLabel: { type: String, default: '' },
  // 群聊我方最后一条消息的已读人数标签：'N人已读'，空字符串则不展示
  readCountLabel: { type: String, default: '' },
})

const isAudio = computed(() => props.msg.msgType === 'AUDIO' && props.msg.audio)
const isPlaying = ref(false)
// 语音时长展示：无则显示 1，避免空态
const audioDurationText = computed(() => (props.msg.audioDuration || 1) + '"')

// 订阅全局播放状态：其他气泡播放时本气泡自动取消高亮
let unsubscribe = null
watch(
    () => props.msg,
    () => {
      if (isAudio.value) {
        unsubscribe = subscribePlayState((playingKey) => {
          isPlaying.value = playingKey === props.msg.audio
        })
      } else if (unsubscribe) {
        unsubscribe()
        unsubscribe = null
        isPlaying.value = false
      }
    },
    { immediate: true }
)

// 点击语音气泡：开始播放 / 再次点击停止，由 recorder util 统一管理互斥
const togglePlay = () => {
  if (isPlaying.value) {
    playAudio(props.msg.audio, props.msg.audio)
    return
  }
  playAudio(props.msg.audio, props.msg.audio, () => {
    isPlaying.value = false
  })
}
</script>

<template>
  <view class="msg-row" :class="msg.mine ? 'msg-row-right' : 'msg-row-left'">
    <avatar :avatar="msg.avatar" :nickname="msg.nickname" :size="76" />
    <view class="msg-main">
      <text v-if="!msg.mine && showNickname" class="msg-nickname">{{ msg.nickname }}</text>
      <view class="msg-bubble" :class="msg.mine ? 'bubble-mine' : 'bubble-other'">
        <!-- 语音消息：左侧话筒图标 + 时长，播放中切换为音波动画 -->
        <view v-if="isAudio" class="audio-row" :class="isPlaying ? 'audio-playing' : ''" @click="togglePlay">
          <text :class="['audio-icon', isPlaying ? 'audio-icon-playing' : '']">{{ isPlaying ? '♫' : '▷' }}</text>
          <text class="audio-duration" :class="msg.mine ? 'audio-duration-mine' : ''">{{ audioDurationText }}</text>
        </view>
        <!-- 文本消息 -->
        <text v-else class="msg-content">{{ msg.content }}</text>
      </view>
      <view class="msg-meta" :class="msg.mine ? 'meta-right' : ''">
        <text class="msg-time">{{ msg.time }}</text>
        <text v-if="statusLabel" class="msg-status">{{ statusLabel }}</text>
        <text v-if="readCountLabel" class="msg-status">{{ readCountLabel }}</text>
      </view>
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
/* 语音气泡 */
.audio-row {
  display: flex;
  align-items: center;
  gap: 14rpx;
  min-width: 160rpx;
  padding: 4rpx 0;
}
.audio-icon {
  font-size: 36rpx;
  line-height: 1;
  color: #333333;
  transition: opacity 0.2s;
}
.bubble-mine .audio-icon {
  color: #ffffff;
}
.audio-icon-playing {
  animation: audio-wave 1s ease-in-out infinite;
}
@keyframes audio-wave {
  0%, 100% {
    opacity: 1;
  }
  50% {
    opacity: 0.35;
  }
}
.audio-duration {
  font-size: 28rpx;
  color: #333333;
  margin-left: auto;
}
.bubble-mine .audio-duration {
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
.msg-meta {
  display: flex;
  align-items: center;
  gap: 8rpx;
}
.meta-right {
  justify-content: flex-end;
}
.msg-status {
  font-size: 22rpx;
  color: #999999;
  margin-top: 6rpx;
}
</style>