<script setup>
import { ref, computed, watch } from 'vue'
import { playAudio, subscribePlayState } from '../../utils/recorder.js'
import { resolveFileUrl } from '../../utils/file.js'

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
const isImage = computed(() => props.msg.msgType === 'IMAGE' && props.msg.image)
const isFile = computed(() => props.msg.msgType === 'FILE' && props.msg.file)
const imageUrl = computed(() => resolveFileUrl(props.msg.image))
const fileUrl = computed(() => resolveFileUrl(props.msg.file))
const fileNameText = computed(() => props.msg.fileName || '文件')
const fileSizeText = computed(() => formatFileSize(props.msg.fileSize))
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

// 文件大小展示：自动换算 B/KB/MB/GB
const formatFileSize = (size) => {
  const n = Number(size) || 0
  if (n < 1024) return n + 'B'
  if (n < 1024 * 1024) return (n / 1024).toFixed(1) + 'KB'
  if (n < 1024 * 1024 * 1024) return (n / 1024 / 1024).toFixed(1) + 'MB'
  return (n / 1024 / 1024 / 1024).toFixed(1) + 'GB'
}

// 点击图片：全屏预览（内存加载展示，关闭即清除，不落盘）
const previewImage = () => {
  if (!imageUrl.value) return
  uni.previewImage({ urls: [imageUrl.value], current: imageUrl.value })
}

// 预览文件：内存下载到临时文件后交给系统打开，临时文件随预览关闭被清除
const previewFile = () => {
  if (!fileUrl.value) return
  // H5 无文件预览 API：新标签页打开，由浏览器内置能力直接展示（PDF/文本等）
  // #ifdef H5
  window.open(fileUrl.value, '_blank')
  return
  // #endif
  // App 端 openDocument 按文件扩展名匹配系统打开器；不指定 filePath 落到 uniapp_temp 的
  // 临时文件往往无后缀，导致报 openDocument:fail not found 3th activity，故指定带后缀的路径
  const safeName = fileNameText.value
    ? String(fileNameText.value).replace(/[\\/]/g, '_')
    : 'preview_' + new Date().getTime()
  const targetPath = '_doc/chat-preview/' + safeName
  uni.showLoading({ title: '加载中' })
  uni.downloadFile({
    url: fileUrl.value,
    filePath: targetPath,
    success: (res) => {
      uni.hideLoading()
      if (res.statusCode !== 200 || !res.tempFilePath) {
        const hint = (res && res.statusCode) ? '状态码 ' + res.statusCode : '未返回文件'
        uni.showToast({ title: '预览失败：' + hint, icon: 'none' })
        return
      }
      uni.openDocument({
        filePath: res.tempFilePath,
        showMenu: false,
        fail: (e) => {
          const errMsg = ((e && e.errMsg) || (e && (e.message || String(e))) || '').slice(0, 60)
          uni.showToast({
            title: errMsg ? ('打开失败：' + errMsg) : '当前格式暂不支持预览，请安装对应阅读器后重试',
            icon: 'none',
          })
        },
      })
    },
    fail: (e) => {
      uni.hideLoading()
      const errMsg = ((e && e.errMsg) || (e && (e.message || String(e))) || '').slice(0, 60)
      uni.showToast({ title: '预览失败' + (errMsg ? '：' + errMsg : ''), icon: 'none' })
    },
  })
}

// 下载文件：下载后保存到本地持久目录（真正落到本地硬盘）
const downloadFile = () => {
  if (!fileUrl.value) return
  // H5 无本地持久目录：用 a 标签触发浏览器下载，由浏览器落盘到本地下载目录
  // #ifdef H5
  const a = document.createElement('a')
  a.href = fileUrl.value
  a.download = fileNameText.value || 'download'
  document.body.appendChild(a)
  a.click()
  document.body.removeChild(a)
  uni.showToast({ title: '已发起下载', icon: 'none' })
  return
  // #endif
  uni.showLoading({ title: '下载中' })
  uni.downloadFile({
    url: fileUrl.value,
    success: (res) => {
      if (res.statusCode !== 200) {
        uni.hideLoading()
        uni.showToast({ title: '下载失败', icon: 'none' })
        return
      }
      uni.saveFile({
        tempFilePath: res.tempFilePath,
        success: () => {
          uni.hideLoading()
          uni.showToast({ title: '已保存到本地', icon: 'none' })
        },
        fail: () => {
          uni.hideLoading()
          uni.showToast({ title: '保存失败', icon: 'none' })
        },
      })
    },
    fail: () => {
      uni.hideLoading()
      uni.showToast({ title: '下载失败', icon: 'none' })
    },
  })
}
</script>

<template>
  <view class="msg-row" :class="msg.mine ? 'msg-row-right' : 'msg-row-left'">
    <avatar :avatar="msg.avatar" :nickname="msg.nickname" :size="76" />
    <view class="msg-main">
      <text v-if="!msg.mine && showNickname" class="msg-nickname">{{ msg.nickname }}</text>
      <view class="msg-bubble" :class="[msg.mine ? 'bubble-mine' : 'bubble-other', isImage || isFile ? 'bubble-media' : '']">
        <!-- 语音消息：左侧话筒图标 + 时长，播放中切换为音波动画 -->
        <view v-if="isAudio" class="audio-row" :class="isPlaying ? 'audio-playing' : ''" @click="togglePlay">
          <text :class="['audio-icon', isPlaying ? 'audio-icon-playing' : '']">{{ isPlaying ? '♫' : '▷' }}</text>
          <text class="audio-duration" :class="msg.mine ? 'audio-duration-mine' : ''">{{ audioDurationText }}</text>
        </view>
        <!-- 图片消息：缩略图展示，点击全屏预览（内存预览，关闭即清空，不落盘） -->
        <view v-else-if="isImage" class="image-row" @click="previewImage">
          <image class="msg-image" :src="imageUrl" mode="aspectFill" />
        </view>
        <!-- 文件消息：文件卡片，预览为内存临时打开、下载保存到本地硬盘 -->
        <view v-else-if="isFile" class="file-row">
          <text class="file-icon">📄</text>
          <view class="file-main">
            <text class="file-name">{{ fileNameText }}</text>
            <text class="file-meta">{{ fileSizeText }}</text>
          </view>
          <view class="file-ops">
            <text class="file-op" @click="previewFile">预览</text>
            <text class="file-op" @click="downloadFile">下载</text>
          </view>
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
/* 图片/文件气泡：去掉外层内边距，让内容贴边展示 */
.bubble-media {
  padding: 0;
}
.msg-content {
  font-size: 30rpx;
  color: #333333;
  word-break: break-all;
}
.bubble-mine .msg-content {
  color: #ffffff;
}
/* 图片气泡：缩略图圆角贴边，点击全屏预览 */
.image-row {
  border-radius: 12rpx;
  overflow: hidden;
  background: #f0f2f5;
}
.msg-image {
  display: block;
  width: 320rpx;
  height: 320rpx;
}
.msg-row-right .msg-image,
.msg-row-left .msg-image {
  max-height: 400rpx;
  max-width: 400rpx;
}
/* 文件气泡：图标 + 文件名/大小 + 预览/下载操作 */
.file-row {
  display: flex;
  align-items: center;
  gap: 16rpx;
  min-width: 420rpx;
  padding: 20rpx 24rpx;
  border-radius: 12rpx;
  background: #ffffff;
  box-sizing: border-box;
}
.bubble-mine .file-row {
  background: rgba(255, 255, 255, 0.18);
}
.file-icon {
  font-size: 60rpx;
  line-height: 1;
  flex-shrink: 0;
}
.file-main {
  display: flex;
  flex-direction: column;
  min-width: 0;
  flex: 1;
}
.file-name {
  font-size: 28rpx;
  color: #333333;
  word-break: break-all;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.bubble-mine .file-name {
  color: #ffffff;
}
.file-meta {
  font-size: 24rpx;
  color: #999999;
  margin-top: 4rpx;
}
.bubble-mine .file-meta {
  color: #d9d9d9;
}
.file-ops {
  display: flex;
  flex-direction: row;
  gap: 6rpx;
  margin-left: auto;
  flex-shrink: 0;
}
.file-op {
  font-size: 26rpx;
  color: #007aff;
  background: #f0f2f5;
  border-radius: 8rpx;
  padding: 10rpx 24rpx;
  text-align: center;
}
.bubble-mine .file-op {
  color: #007aff;
  background: #ffffff;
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