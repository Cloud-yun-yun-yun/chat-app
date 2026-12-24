import { useCallback, useEffect, useRef, useState } from 'react'
import type { RecordedAudio } from '@/types/chat'
import { showToast } from '@/utils/request'
import { uploadRecordedBlob } from '@/utils/recorder'

/** 与 frontend H5 端一致：优先 opus/webm，兼顾 ogg/mp4 */
function pickAudioMime(): string {
  if (typeof MediaRecorder === 'undefined' || typeof MediaRecorder.isTypeSupported !== 'function') {
    return ''
  }
  return ['audio/webm;codecs=opus', 'audio/webm', 'audio/ogg;codecs=opus', 'audio/mp4']
    .find((mime) => MediaRecorder.isTypeSupported(mime)) || ''
}

/**
 * 原生麦克风录音 hook（对齐 frontend/src/utils/recorder.js 的 H5 分支）。
 * 不使用 react-media-recorder：它底层走 extendable-media-recorder 兼容层，
 * 在本环境录出的 WebM 只有几百字节静音帧，且默认把 Blob.type 硬编码成 audio/wav。
 */
export function useAudioRecorder(onRecorded: (audio: RecordedAudio) => void | Promise<void>) {
  const recorderRef = useRef<MediaRecorder | null>(null)
  const streamRef = useRef<MediaStream | null>(null)
  const chunksRef = useRef<Blob[]>([])
  const startRef = useRef(0)
  const cbRef = useRef(onRecorded)
  cbRef.current = onRecorded
  const [recording, setRecording] = useState(false)

  const release = useCallback(() => {
    streamRef.current?.getTracks().forEach((track) => track.stop())
    streamRef.current = null
    recorderRef.current = null
    chunksRef.current = []
    setRecording(false)
  }, [])

  const start = useCallback(async () => {
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true })
      const mime = pickAudioMime()
      const recorder = new MediaRecorder(stream, mime ? { mimeType: mime } : undefined)
      streamRef.current = stream
      recorderRef.current = recorder
      chunksRef.current = []
      startRef.current = Date.now()

      recorder.ondataavailable = (e) => {
        if (e.data && e.data.size) chunksRef.current.push(e.data)
      }
      recorder.onstop = async () => {
        const rawMime = recorder.mimeType || mime || 'audio/webm'
        const blob = new Blob(chunksRef.current, { type: rawMime.split(';')[0] })
        const duration = Math.max(1, Math.round((Date.now() - startRef.current) / 1000))
        release()
        if (blob.size === 0 || duration < 1) {
          showToast('说话时间太短')
          return
        }
        const recorded = await uploadRecordedBlob(blob, duration)
        if (recorded) await cbRef.current(recorded)
      }
      recorder.onerror = () => {
        showToast('录音失败，请稍后重试')
        release()
      }
      recorder.start()
      setRecording(true)
    } catch {
      showToast('无法访问麦克风，请检查权限')
      release()
    }
  }, [release])

  const stop = useCallback(() => {
    const recorder = recorderRef.current
    if (recorder && recorder.state === 'recording') {
      recorder.stop()
    } else {
      release()
    }
  }, [release])

  // 组件卸载时释放麦克风
  useEffect(() => () => release(), [release])

  return { recording, start, stop }
}
