<script setup>
import { ref, nextTick, computed, onUnmounted } from 'vue'
import { startRecording, stopRecording, stopPlayback, stopAllRecording } from '../../utils/recorder.js'

const props = defineProps({
  // 顶部标题（群名 / 好友昵称）
  title: { type: String, default: '' },
  // 右上角图标类型（uni-icons type），点击事件通过 rightClick 抛出
  rightIcon: { type: String, default: '' },
  // 对方消息上方是否显示昵称：群聊 true / 私聊 false
  showNickname: { type: Boolean, default: true },
})
const emit = defineEmits(['send', 'sendAudio', 'rightClick'])

const messages = ref([])
const inputValue = ref('')
const scrollBottomId = ref('') // 用于 scroll-into-view 滚动到底部
const smoothScroll = ref(true) // 滚动是否带动画：初始加载瞬间定位，新消息/发送才平滑滚动
const recordingMode = ref(false) // 录音模式：true 时输入框禁用，点击麦克风结束并发送
const recordingRunning = ref(false) // 录音启动中：await 授权期间防止重复点击，不表示"正在录音"

// 切换文本输入 / 录音模式：录音结束时自动上传并抛出发送事件
const toggleRecordMode = async () => {
  // 正在等待麦克风授权/启动：忽略重复点击
  if (recordingRunning.value) return
  // 已进入录音态：点击结束录音并发送
  if (recordingMode.value) {
    const recorded = await stopRecording()
    recordingMode.value = false
    if (recorded && recorded.key) {
      emit('sendAudio', recorded)
    }
    // 录音太短/上传失败等错误提示已由 recorder 内部统一 toast，这里静默恢复输入框
    return
  }
  // 进入录音模式：先启动录音，避免输入框先切换导致麦克风授权弹窗阶段卡在录音态
  recordingRunning.value = true
  const started = await startRecording()
  recordingRunning.value = false
  if (!started) return // 环境不支持/被拒绝：不动 UI，保持在文本输入态
  recordingMode.value = true
}

// 滚动到底部：绑定最后一条消息 id，触发 scroll-into-view
// 传入 smooth=false 时瞬间定位（进页面），默认 smooth=true 带动画（新消息/发送）
// 先清空再在 nextTick 后赋值：保证新节点已渲染（否则滚动落空），且同一 id 也能重复触发
const scrollToBottom = (smooth = true) => {
  if (messages.value.length === 0) return
  const last = messages.value[messages.value.length - 1]
  const target = 'msg-' + last.id
  smoothScroll.value = smooth
  scrollBottomId.value = ''
  nextTick(() => {
    scrollBottomId.value = target
  })
}

// 历史消息整表替换：瞬间定位到底部
const setMessages = (list) => {
  messages.value = list || []
  scrollToBottom(false)
}
// 追加一条新消息（实时收到 / 乐观插入）：带动画滚到底
// 同 id 已存在时原位替换而非追加，防止 WS 与服务端响应双路径造成重复气泡
const pushMessage = (item) => {
  const idx = messages.value.findIndex((m) => m.id === item.id)
  if (idx >= 0) {
    messages.value.splice(idx, 1, item)
  } else {
    messages.value.push(item)
  }
  scrollToBottom()
}
// 乐观更新：服务端返回后，用真实记录原位替换临时消息
// 替换前先剔除列表里同 id 的旧记录（WS 抢先推回的服务端消息），避免临时消息被替换后出现两条重复
const replaceMessage = (tempId, item) => {
  const idx = messages.value.findIndex((m) => m.id === tempId)
  if (idx >= 0) {
    messages.value = messages.value.filter(
        (m) => m.id !== item.id || m.id === tempId
    )
    const i = messages.value.findIndex((m) => m.id === tempId)
    messages.value.splice(i, 1, item)
  }
  scrollToBottom()
}
// 发送失败回滚：移除临时消息
const removeMessage = (tempId) => {
  messages.value = messages.value.filter((m) => m.id !== tempId)
}

// 已读回执：把我方发出且 id <= lastMsgId 的消息置为已读
const markRead = (lastMsgId) => {
  const limit = Number(lastMsgId)
  if (!limit) return
  messages.value = messages.value.map((m) => {
    const mid = Number(m.id)
    if (m.mine && mid && mid <= limit && m.status !== 'READED') {
      return { ...m, status: 'READED' }
    }
    return m
  })
}

// 最新一条我方消息：只有它展示状态标签（已读 / 已送达），其余不展示
const latestMineMsg = computed(() => {
  for (let i = messages.value.length - 1; i >= 0; i--) {
    if (messages.value[i].mine) return messages.value[i]
  }
  return null
})
const statusLabel = computed(() => {
  const m = latestMineMsg.value
  if (!m || !m.status) return ''
  return m.status === 'READED' ? '已读' : '已送达'
})

// 群聊已读人数标签：只在最新一条我方消息上展示"N人已读"
const latestMineReadLabel = computed(() => {
  const m = latestMineMsg.value
  if (!m || !m.readCount) return ''
  return `${m.readCount}人已读`
})

// 群已读人数权威覆盖：按消息 id 直接更新对应消息的已读人数（进入页面 / 收到已读事件时调用）
const updateReadCount = (messageId, readCount) => {
  const id = Number(messageId)
  if (!id) return
  messages.value = messages.value.map((m) => {
    if (Number(m.id) === id) {
      return { ...m, readCount: Number(readCount) || 0 }
    }
    return m
  })
}

// 输入框回车发送，内容交给页面处理
const handleSend = () => {
  const content = (inputValue.value || '').trim()
  if (!content) {
    uni.showToast({ title: '消息不能为空', icon: 'none' })
    return
  }
  inputValue.value = ''
  emit('send', content)
}

const goBack = () => {
  if (getCurrentPages().length <= 1) {
    uni.switchTab({ url: '/pages/message/message' })
    return
  }
  uni.navigateBack()
}

// 组件卸载：停止正在播放/录制的音频，避免离开聊天页后仍持续出声或占用麦克风
onUnmounted(() => {
  stopPlayback()
  stopAllRecording()
  recordingRunning.value = false
  recordingMode.value = false
})

defineExpose({ setMessages, pushMessage, replaceMessage, removeMessage, markRead, updateReadCount })
</script>

<template>
  <view class="chat-view-page">
    <view class="status-bar-placeholder"></view>

    <view class="chat-view-header">
      <view class="header-left">
        <uni-icons type="left" size="30" @click="goBack"></uni-icons>
      </view>
      <view class="header-center">
        <text>{{ title }}</text>
      </view>
      <view class="header-right">
        <uni-icons :type="rightIcon" size="30" @click="emit('rightClick')"></uni-icons>
      </view>
    </view>

    <!-- 中间消息滚动区 -->
    <scroll-view
        class="chat-view-body"
        scroll-y
        :scroll-into-view="scrollBottomId"
        :scroll-with-animation="smoothScroll"
    >
      <view v-if="messages.length === 0" class="empty-tip">
        <text>暂无消息，来打个招呼吧~</text>
      </view>
      <message-bubble
          v-for="msg in messages"
          :key="msg.id"
          :id="'msg-' + msg.id"
          :msg="msg"
          :show-nickname="showNickname"
          :status-label="msg.mine && msg.id === latestMineMsg?.id ? statusLabel : ''"
          :read-count-label="msg.mine && msg.id === latestMineMsg?.id ? latestMineReadLabel : ''"
      />
    </scroll-view>

    <view class="chat-view-foot">
      <view class="mic-btn" @click="toggleRecordMode">
        <uni-icons :type="recordingMode ? 'sound-filled' : 'mic'" size="26"></uni-icons>
      </view>
      <uni-easyinput
          v-if="!recordingMode"
          class="custom-input"
          maxlength="500"
          placeholder="请输入信息"
          confirm-type="send"
          @confirm="handleSend"
          v-model="inputValue"
      />
      <view v-else class="record-placeholder">点击结束录音并发送</view>
    </view>
  </view>
</template>

<style scoped>
.chat-view-page {
  background-color: #f8f8f8;
  height: 100vh;
  display: flex;
  flex-direction: column;
  position: relative;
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
  flex: 1;
  min-height: 0;
  padding: 10px 12px;
  box-sizing: border-box;
}

.empty-tip {
  padding: 80rpx 0;
  display: flex;
  align-items: center;
  justify-content: center;
}
.empty-tip text {
  font-size: 26rpx;
  color: #999999;
}

.chat-view-foot {
  height: 60px;
  background-color: #ffffff;
  flex-shrink: 0;
  border-top: 1px solid #eeeeee;
  box-sizing: border-box;
  padding: 8rpx 16rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 15rpx;
}
.custom-input {
  flex: 1;
}

.mic-btn {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 6rpx;
  color: #666666;
}

.record-placeholder {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  height: 40px;
  border-radius: 8px;
  background-color: #f2f2f2;
  color: #999999;
  font-size: 28rpx;
}
</style>