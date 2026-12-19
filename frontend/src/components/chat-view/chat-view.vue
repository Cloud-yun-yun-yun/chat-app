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
const emit = defineEmits(['send', 'sendAudio', 'sendImage', 'sendFile', 'rightClick'])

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

// 本对话序列号最大的消息：只有它展示已读/未读（或群已读人数）
// 取消息 id 最大者；末尾尚未确认的乐观临时消息（tmp-xxx）id 非数字，排在最后即视为最新
const latestMessage = computed(() => {
  const list = messages.value
  if (list.length === 0) return null
  let target = null
  let maxId = -1
  for (const m of list) {
    const mid = Number(m.id)
    if (!isNaN(mid) && mid > maxId) {
      maxId = mid
      target = m
    }
  }
  const last = list[list.length - 1]
  if (isNaN(Number(last.id))) target = last
  return target
})

// 序列号最大的消息是我方发送的才展示状态标签；对方消息不展示
const statusTargetMsg = computed(() => {
  const m = latestMessage.value
  return m && m.mine ? m : null
})

const statusLabel = computed(() => {
  const m = statusTargetMsg.value
  if (!m || !m.status) return ''
  return m.status === 'READED' ? '已读' : '已送达'
})

// 群聊已读人数标签：只在序列号最大的我方消息上展示"N人已读"
const latestMineReadLabel = computed(() => {
  const m = statusTargetMsg.value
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

// 附件入口：弹出选择"发送图片 / 发送文件"，文件格式与后端白名单保持一致
const openAttachment = () => {
  uni.showActionSheet({
    itemList: ['发送图片', '发送文件'],
    success: (res) => {
      if (res.tapIndex === 0) {
        chooseImage()
      } else if (res.tapIndex === 1) {
        chooseFile()
      }
    },
  })
}

// 选择图片：相册或拍照，路径交给页面执行上传 + 发送
const chooseImage = () => {
  uni.chooseImage({
    count: 1,
    sizeType: ['compressed'],
    sourceType: ['album', 'camera'],
    success: (res) => {
      const path = res.tempFilePaths && res.tempFilePaths[0]
      if (path) emit('sendImage', path)
    },
  })
}

// 选择文件：按平台适配文件选择能力，带出文件名与大小，路径交给页面执行上传 + 发送
const chooseFile = () => {
  // 微信小程序：uni.chooseFile 底层实际是 wx.chooseMessageFile，需经聊天记录选文件，返回 tempFiles 含 name/size/path
  // #ifdef MP-WEIXIN
  wx.chooseMessageFile({
    count: 1,
    type: 'file',
    success: (res) => {
      const f = (res.tempFiles && res.tempFiles[0]) || {}
      if (!f.path) return
      emit('sendFile', {
        path: f.path,
        name: f.name || fileNameFromPath(f.path),
        size: f.size || 0,
      })
    },
    fail: () => uni.showToast({ title: '未选择文件', icon: 'none' }),
  })
  return
  // #endif

  // App 端 uni.chooseFile 官方平台表标 x（未实现）：Android 按官方指引走 Native.js（无需原生插件），iOS 需原生插件暂给提示
  // #ifdef APP-PLUS
  if (plus.os && plus.os.name === 'Android') {
    androidPickFile()
  } else {
    uni.showToast({ title: 'iOS 端选择文件暂不支持，请使用 H5 端', icon: 'none' })
  }
  return
  // #endif

  // H5 端：uni.chooseFile 官方支持（extension 参数同样仅 H5 生效）
  try {
    uni.chooseFile({
      count: 1,
      type: 'all',
      extension: ['doc', 'docx', 'pdf', 'xls', 'xlsx', 'ppt', 'pptx', 'txt', 'zip', 'rar', '7z'],
      success: (res) => {
        const path = res.tempFilePaths && res.tempFilePaths[0]
        if (!path) return
        const f = (res.tempFiles && res.tempFiles[0]) || {}
        emit('sendFile', {
          path,
          name: f.name || fileNameFromPath(path),
          size: f.size || 0,
        })
      },
      fail: () => uni.showToast({ title: '未选择文件', icon: 'none' }),
    })
  } catch (e) {
    uni.showToast({ title: '当前设备暂不支持选择文件', icon: 'none' })
  }
}

// #ifdef APP-PLUS
const REQ_ANDROID_FILE = 0x0f01
const RESULT_OK = -1
const androidPickFileBusy = ref(false)

// Android 系统文件选择器：ACTION_GET_CONTENT 打开，result 里取 content:// 走 androidConsumeUri 复制到私有目录
const androidPickFile = () => {
  if (androidPickFileBusy.value) return // 去重：等待系统选择器返回期间忽略重复点击
  androidPickFileBusy.value = true
  try {
    const main = plus.android.runtimeMainActivity()
    const Intent = plus.android.importClass('android.content.Intent')
    const intent = new Intent(Intent.ACTION_GET_CONTENT)
    intent.setType('*/*')
    intent.addCategory(Intent.CATEGORY_OPENABLE)
    // 显式申请读取授权，规避部分 ROM 返回的 uri 未带 read grant 导致 openInputStream 被拒
    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // 超时兜底：个别 ROM 取消/异常时不会回调 onActivityResult，避免 busy 卡死导致后续点击无反应
    setTimeout(() => {
      androidPickFileBusy.value = false
    }, 60000)
    // 覆写本 Activity 的 onActivityResult 拿选择结果，处理后恢复为空（一次性）
    main.onActivityResult = (requestCode, resultCode, data) => {
      main.onActivityResult = null
      androidPickFileBusy.value = false
      if (requestCode !== REQ_ANDROID_FILE || resultCode !== RESULT_OK || !data) return
      const uri = data.getData()
      if (uri) androidConsumeUri(uri)
    }
    main.startActivityForResult(intent, REQ_ANDROID_FILE)
  } catch (e) {
    androidPickFileBusy.value = false
    uni.showToast({ title: '打开文件选择器失败', icon: 'none' })
  }
}

// content:// 流复制到应用私有 _doc 临时目录，得到可上传的本地路径后原路走 sendFile
const androidConsumeUri = (uri) => {
  try {
    const main = plus.android.runtimeMainActivity()
    const resolver = main.getContentResolver()
    // provider 元数据（名字/大小）读取：query 带多重重载，部分基座 Direct Call 解析不到，
    // 统一用 plus.android.invoke 反射调用，读不到再往下走多重兜底
    let name = ''
    let size = 0
    try {
      const cursor = plus.android.invoke(resolver, 'query', uri, null, null, null, null)
      if (cursor && plus.android.invoke(cursor, 'moveToFirst')) {
        const nIdx = plus.android.invoke(cursor, 'getColumnIndex', '_display_name')
        if (nIdx >= 0) name = plus.android.invoke(cursor, 'getString', nIdx) + ''
        const sIdx = plus.android.invoke(cursor, 'getColumnIndex', '_size')
        if (sIdx >= 0) size = plus.android.invoke(cursor, 'getLong', sIdx)
      }
      if (cursor) plus.android.invoke(cursor, 'close')
    } catch (e) {
      console.warn('[chat-view] query metadata failed:', e)
    }
    if (!name) {
      // 兜底 1：从 uri 路径取末段，解码 percent 编码
      try {
        const segs = (uri.getPath() + '').split('/')
        name = decodeURIComponent(segs[segs.length - 1] || '')
      } catch (e) {
        name = ''
      }
    }
    if (!name || /^\d+$/.test(name)) {
      // 兜底 2：DocumentsProvider 常见返回数字 id，起一个可读名
      name = 'file_' + new Date().getTime()
    }
    const cleanName = String(name).replace(/[\\/]/g, '_')
    const dirPath = plus.io.convertLocalFileSystemURL('_doc') + '/chat-tmp/'
    const File = plus.android.importClass('java.io.File')
    new File(dirPath).mkdirs()
    const input = plus.android.invoke(resolver, 'openInputStream', uri)
    const FileOutputStream = plus.android.importClass('java.io.FileOutputStream')
    const fos = new FileOutputStream(dirPath + cleanName)
    // 原生 NIO 复制：全程在 Java 层完成，字节内容根本不经过 JS 侧。
    // 此前的 read(buf) 数组在 JSDK 桥接后 JS 持有的只有数组快照（read 写入的内容不回流），
    // 最终 write 出去的全是初始化的 0，文件被写成"同字节数、全 0"的空壳。
    // transferFrom(ReadableByteChannel, position, count) 从输入通道直灌输出通道，
    // JSDK 层只传对象引用，不碰字节数组，天然规避上述问题。
    const Channels = plus.android.importClass('java.nio.channels.Channels')
    const inputChannel = Channels.newChannel(input)
    const outputChannel = plus.android.invoke(fos, 'getChannel')
    const copied = plus.android.invoke(outputChannel, 'transferFrom', inputChannel, 0, 2147483647)
    plus.android.invoke(inputChannel, 'close')
    plus.android.invoke(outputChannel, 'close')
    plus.android.invoke(input, 'close')
    plus.android.invoke(fos, 'close')
    // 完整性校验：provider 声明了 size 就数值对账，对不上说明复制被中断，本地副本不可用
    if (size > 0 && copied > 0 && copied !== size) {
      console.warn(`[chat-view] file copy incomplete: expected=${size}, got=${copied}, ${cleanName}`)
    }
    const targetPath = dirPath + cleanName
    if (size > 0) {
      emit('sendFile', { path: targetPath, name: cleanName, size })
    } else {
      // 元数据里没拿到大小：文件已落盘，用 uni.getFileInfo 读真实字节数
      uni.getFileInfo({
        filePath: targetPath,
        success: (info) => emit('sendFile', { path: targetPath, name: cleanName, size: (info && info.size) || 0 }),
        fail: () => emit('sendFile', { path: targetPath, name: cleanName, size: 0 }),
      })
    }
  } catch (e) {
    androidPickFileBusy.value = false
    const errMsg = (e && e.message) ? e.message : (e ? String(e) : 'unknown')
    console.error('[chat-view] androidConsumeUri error:', e, uri && uri.toString())
    uni.showToast({ title: '读取文件失败：' + errMsg, icon: 'none' })
  }
}
// #endif

// 从路径中提取文件名（依赖 tempFiles 不含 name 时的兜底）
const fileNameFromPath = (p) => {
  const i = Math.max(p.lastIndexOf('/'), p.lastIndexOf('\\'))
  return i >= 0 ? p.slice(i + 1) : p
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
          :status-label="msg.id === latestMessage?.id ? statusLabel : ''"
          :read-count-label="msg.id === latestMessage?.id ? latestMineReadLabel : ''"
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
      <view class="plus-btn" @click="openAttachment">
        <uni-icons type="plusempty" size="28"></uni-icons>
      </view>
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

.plus-btn {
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