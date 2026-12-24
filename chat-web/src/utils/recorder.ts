import { Howl, Howler } from 'howler'
import { uploadAudio } from '@/api'
import type { RecordedAudio } from '@/types/chat'
import { resolveFileUrl } from '@/utils/file'
import { showToast } from '@/utils/request'

// 播放由 howler 统一托管（全局互斥）；录音由 useAudioRecorder 负责，这里只处理上传
let current: Howl | null = null
let currentKey = ''
const listeners = new Set<(key: string) => void>()

function notifyPlayState() {
  listeners.forEach((fn) => fn(currentKey))
}

/** useReactMediaRecorder 的 onStop 回调里调用：上传录音并组装发送载荷 */
export async function uploadRecordedBlob(blob: Blob, durationSec: number): Promise<RecordedAudio | null> {
  const duration = Math.max(1, durationSec)
  if (blob.size === 0 || durationSec < 1) {
    showToast('说话时间太短')
    return null
  }
  // Opus 正常说话 3 秒通常 10KB+，若每秒不足 600B 基本是没采集到声音
  if (blob.size / duration < 600) {
    showToast('未检测到明显声音，请检查麦克风输入设备')
  }
  const mime = blob.type || 'audio/webm'
  const ext = mime.includes('mp4') ? 'm4a' : mime.includes('ogg') ? 'ogg' : 'webm'
  const file = new File([blob], `voice.${ext}`, { type: mime })
  try {
    const vo = await uploadAudio(file)
    return vo?.key ? { key: vo.key, url: vo.url, duration } : null
  } catch {
    showToast('上传失败，请稍后重试')
    return null
  }
}

/** 播放语音：点击正在播放的气泡则停止，返回 true 表示开始播放 */
export function playAudio(url: string, key: string): boolean {
  if (!url) return false
  const src = resolveFileUrl(url)
  if (currentKey === key) {
    stopPlayback()
    return false
  }
  Howler.stop()
  current?.unload()
  currentKey = key
  // 旧消息的文件 key 可能没有扩展名（如 audio/xxx），Howler 会直接报 "No codec support"。
  // html5 模式由浏览器按后端返回的 Content-Type 解码，指定一个受支持的 format 即可绕过扩展名检查。
  const ext = /\.([^.]+)$/.exec(src.split('?')[0])?.[1]?.toLowerCase()
  const format = ext && Howler.codecs(ext) ? undefined : ['webm', 'mp3', 'm4a', 'wav', 'ogg']
  const sound = new Howl({
    src: [src],
    format,
    html5: true,
    onend: () => stopPlayback(),
    onloaderror: () => {
      stopPlayback()
      showToast('语音加载失败，请重试')
    },
    onplayerror: () => {
      stopPlayback()
      showToast('语音播放失败，请重试')
    },
  })
  current = sound
  sound.play()
  notifyPlayState()
  return true
}

export function stopPlayback() {
  currentKey = ''
  current = null
  Howler.stop()
  notifyPlayState()
}

export function subscribePlayState(fn: (key: string) => void): () => void {
  listeners.add(fn)
  return () => listeners.delete(fn)
}
