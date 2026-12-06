import { uploadAudio } from '../api/bussiness.js'
import { resolveFileUrl } from './file.js'

// 录音 util（Web/H5）：基于浏览器原生 getUserMedia + MediaRecorder 录制并自动上传。
// 视图层只调用 startRecording / stopRecording / playAudio / stopPlayback，
// 不做录音、上传、播放等内部操作。

// 录音状态
let mediaRecorder = null
let mediaStream = null
let chunks = []
let startTime = 0
let activeStop = null // 当前一次 stopRecording 的兑现器

// 播放状态
let innerAudio = null // 全局唯一播放器，避免多条语音同时出声
let currentUrl = '' // 正在播放的音频地址（同源 /files/...）
let currentKey = '' // 当前播放的标识（消息 audio key），用于气泡互斥高亮
let endedHandler = null // 当前播放结束回调
let playGeneration = 0 // 播放代际号：断开旧音频异步结束事件与新播放状态的关联
const playListeners = new Set() // 播放状态订阅者（消息气泡注册，用于互斥高亮）

function notifyPlayState() {
  playListeners.forEach((fn) => {
    try {
      fn(currentKey, currentUrl)
    } catch (e) {
      // 单个订阅者异常不影响其他气泡
    }
  })
}

// 挑选浏览器支持的音频 MIME：优先 opus/webm，兼顾 ogg/mp4
function pickAudioMime() {
  const candidates = ['audio/webm;codecs=opus', 'audio/webm', 'audio/ogg;codecs=opus', 'audio/mp4']
  for (const mime of candidates) {
    try {
      if (MediaRecorder.isTypeSupported(mime)) return mime
    } catch (e) {
      // 部分环境未实现 isTypeSupported，继续尝试下一个
    }
  }
  return ''
}

// 录音停止：把采集到的分片组装成文件上传
function handleStop() {
  const mime = (mediaRecorder && mediaRecorder.mimeType) || pickAudioMime() || 'audio/webm'
  const blob = new Blob(chunks, { type: mime })
  const duration = Math.max(1, Math.round((Date.now() - startTime) / 1000))
  const stream = mediaStream
  cleanup()
  if (blob.size === 0 || duration < 1) {
    uni.showToast({ title: '说话时间太短', icon: 'none' })
    finishStop(null)
    return
  }
  // uni.uploadFile 可直接接收 File/Blob 对象
  const file = typeof File !== 'undefined'
      ? new File([blob], 'voice.' + (mime.includes('mp4') ? 'mp4' : 'webm'), { type: mime })
      : blob
  uploadAudio(file)
      .then((data) => finishStop(data && data.key ? { key: data.key, url: data.url, duration } : null))
      .catch(() => {
        uni.showToast({ title: '上传失败，请稍后重试', icon: 'none' })
        finishStop(null)
      })
  // 录音内容已捕获，停掉麦克风轨道以免一直占用
  if (stream && stream.getTracks) {
    stream.getTracks().forEach((t) => t.stop())
  }
}

// 录音状态清理（不停止已捕获的分片）
function cleanup() {
  mediaRecorder = null
  chunks = []
  startTime = 0
}

// 结束一次录音上传流程，只兑现一次
function finishStop(result) {
  if (activeStop) {
    const { resolve } = activeStop
    activeStop = null
    resolve(result)
  }
}

// 开始录音：返回 true=已开始；false=麦克风被拒绝（不进入录音态）
export async function startRecording() {
  try {
    const stream = await navigator.mediaDevices.getUserMedia({ audio: true })
    const mime = pickAudioMime()
    mediaRecorder = new MediaRecorder(stream, mime ? { mimeType: mime } : undefined)
    mediaStream = stream
    chunks = []
    startTime = Date.now()
    mediaRecorder.ondataavailable = (e) => {
      if (e.data && e.data.size) chunks.push(e.data)
    }
    mediaRecorder.onstop = handleStop
    mediaRecorder.onerror = () => {
      uni.showToast({ title: '录音失败，请稍后重试', icon: 'none' })
      if (mediaStream && mediaStream.getTracks) {
        mediaStream.getTracks().forEach((t) => t.stop())
      }
      cleanup()
      finishStop(null)
    }
    mediaRecorder.start()
    return true
  } catch (e) {
    uni.showToast({ title: '无法访问麦克风，请检查权限', icon: 'none' })
    return false
  }
}

// 停止录音并自动上传，返回 Promise<{ key, url, duration }|null>
export function stopRecording() {
  return new Promise((resolve) => {
    activeStop = { resolve }
    if (mediaRecorder && mediaRecorder.state === 'recording') {
      mediaRecorder.stop() // 触发 onstop -> handleStop
    } else {
      finishStop(null)
    }
    // 兜底：录制/上传卡死时也放行，避免视图层永久等待
    setTimeout(() => {
      if (activeStop) {
        const resolveFn = activeStop.resolve
        activeStop = null
        resolveFn(null)
      }
    }, 10000)
  })
}

// 停止所有录音（组件卸载时兜底释放麦克风）
export function stopAllRecording() {
  if (mediaRecorder && mediaRecorder.state === 'recording') {
    try {
      mediaRecorder.stop()
    } catch (e) {
      // 忽略
    }
  }
  if (mediaStream) {
    if (mediaStream.getTracks) {
      mediaStream.getTracks().forEach((t) => t.stop())
    }
    mediaStream = null
    cleanup()
  }
}

// 播放音频：url 可为对象存储 key 或绝对地址，统一走 /files 同源回显代理
// key 为消息的唯一标识（audio key），用于气泡互斥高亮；onEnded 为播放结束/出错回调
// 返回 true=开始播放，false=点击的是正在播放的气泡已停止
export function playAudio(url, key, onEnded) {
  if (!url) return false
  const src = resolveFileUrl(url)
  // 点击的是正在播放的气泡：先停止再返回，避免 stop 触发的异步 onEnded 干扰后续判断
  if (currentUrl === src) {
    playGeneration++ // 使当前实例已注册的结束回调失效
    if (innerAudio) innerAudio.stop()
    currentUrl = ''
    currentKey = ''
    endedHandler = null
    notifyPlayState()
    return false
  }
  if (!innerAudio) {
    innerAudio = uni.createInnerAudioContext()
  }
  // 开始新一代播放：旧音频 stop 触发的异步 onEnded 因代际不匹配被忽略，不会误清新播状态
  playGeneration++
  const gen = playGeneration
  innerAudio.onEnded(() => {
    if (gen !== playGeneration) return
    endPlayback()
  })
  innerAudio.onError(() => {
    if (gen !== playGeneration) return
    endPlayback()
  })
  endedHandler = onEnded || null
  innerAudio.src = src
  innerAudio.play()
  currentUrl = src
  currentKey = key || src
  notifyPlayState()
  return true
}

// 统一收敛播放结束/出错：清空播放态并通知订阅者
function endPlayback() {
  currentUrl = ''
  currentKey = ''
  if (endedHandler) {
    const cb = endedHandler
    endedHandler = null
    cb()
  }
  notifyPlayState()
}

// 停止所有播放（切换页面 / 音播中再次点击时兜底）
export function stopPlayback() {
  playGeneration++ // 使所有已注册结束回调失效，避免停止瞬间误清播放态
  if (innerAudio) {
    innerAudio.stop()
  }
  currentUrl = ''
  currentKey = ''
  endedHandler = null
  notifyPlayState()
}

// 订阅播放状态：返回取消函数；回调参数 (playingKey, playingUrl)，playingKey 为空表示未播放
export function subscribePlayState(fn) {
  playListeners.add(fn)
  return () => playListeners.delete(fn)
}