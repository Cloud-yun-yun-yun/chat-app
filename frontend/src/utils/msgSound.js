// 新消息提示音：独立 InnerAudioContext，不与 recorder.js 的语音消息播放器共用，
// 避免收到提示音时打断正在播放的语音气泡。
//
// 分级滑动冷却（按类型独立计时，群聊刷屏不会压住同期的私聊提醒）：
//   群聊 6s / 私聊 3s / 好友申请不节流（低频且重要）
// 用「距上次响 N 秒内不响」的滑动窗口，而不是整点边界，避免假连响。
// 音频文件为 QQ 经典消息提示音（0.8s 短音，48kHz 立体声 PCM）。

const TIP_SRC = '/static/audio/msg-tip.wav'
const COOLDOWN = { GROUP: 6 * 1000, USER: 3 * 1000, NOTICE: 0 }
const lastPlayAt = { GROUP: 0, USER: 0, NOTICE: 0 }

let audio = null

function getAudio() {
  if (!audio) {
    audio = uni.createInnerAudioContext()
    audio.src = TIP_SRC
    // 播放失败只记日志，绝不影响消息主流程
    audio.onError((e) => console.warn('[msgSound] play error', e))
  }
  return audio
}

/**
 * 播放提示音
 * @param {'GROUP'|'USER'|'NOTICE'} kind 消息类型
 * @returns {boolean} 本次是否真的播放（被冷却拦下时返回 false）
 */
export function playMsgTip(kind = 'USER') {
  const key = Object.prototype.hasOwnProperty.call(COOLDOWN, kind) ? kind : 'USER'
  const now = Date.now()
  if (now - lastPlayAt[key] < COOLDOWN[key]) return false
  lastPlayAt[key] = now
  try {
    const a = getAudio()
    a.stop() // 重置到开头，避免上一轮尾音叠加
    a.play()
  } catch (e) {
    console.warn('[msgSound] play fail', e)
  }
  return true
}
