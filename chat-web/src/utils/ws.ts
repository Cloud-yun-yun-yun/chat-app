import { getToken } from '@/utils/request'

/**
 * 全局 WebSocket 客户端（与 frontend H5 端 utils/ws.js 协议一致）。
 * 连独立 netty-service 的 8878 端口：ws(s)://<host>:8878/ws/chat?token=<token>
 * 心跳契约：每 25s 发 PING，超过 30s 未收到任何报文判定假死并主动重连。
 */
const WS_BASE = `${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.hostname}:8878`
const PING_INTERVAL = 25000
const PONG_TIMEOUT = 30000
const MAX_RETRY_INTERVAL = 30000

let socket: WebSocket | null = null
let connected = false
let connecting = false
let manualClose = false
let reconnectTimer: number | undefined
let hbTimer: number | undefined
let watchdogTimer: number | undefined
let retry = 0
let lastBeatAt = 0
const handlers = new Set<(msg: any) => void>()

export function connect() {
  if (connected || connecting) return
  const token = getToken()
  if (!token) return

  manualClose = false
  connecting = true
  let ws: WebSocket
  try {
    ws = new WebSocket(`${WS_BASE}/ws/chat?token=${encodeURIComponent(token)}`)
  } catch {
    connecting = false
    return
  }
  socket = ws

  ws.onopen = () => {
    // 旧连接延迟触发的 open 不应覆盖新连接状态
    if (socket !== ws) return
    connected = true
    connecting = false
    retry = 0
    lastBeatAt = Date.now()
    // 立刻 PING，让服务端第一时间把本连接写入在线表
    window.setTimeout(() => {
      if (connected && socket === ws) send({ type: 'PING' })
    }, 50)
    startHeartbeat()
  }

  ws.onmessage = (event) => {
    if (socket !== ws) return
    lastBeatAt = Date.now()
    let msg: any
    try {
      msg = JSON.parse(event.data)
    } catch {
      return
    }
    handlers.forEach((fn) => {
      try {
        fn(msg)
      } catch (e) {
        console.error('ws handler error', e)
      }
    })
  }

  ws.onclose = () => {
    if (socket !== ws) return
    connected = false
    connecting = false
    stopHeartbeat()
    socket = null
    if (!manualClose) scheduleReconnect()
  }

  ws.onerror = () => {
    // 重连统一交给 onclose，避免重复
  }
}

/** 页面/组件订阅服务端推送，返回取消订阅函数 */
export function onMessage(fn: (msg: any) => void): () => void {
  handlers.add(fn)
  return () => handlers.delete(fn)
}

export function send(obj: unknown) {
  if (!connected || !socket || socket.readyState !== WebSocket.OPEN) return
  socket.send(JSON.stringify(obj))
}

function startHeartbeat() {
  stopHeartbeat()
  hbTimer = window.setInterval(() => send({ type: 'PING' }), PING_INTERVAL)
  watchdogTimer = window.setInterval(() => {
    if (!connected) return
    if (Date.now() - lastBeatAt > PONG_TIMEOUT) {
      socket?.close()
    }
  }, PONG_TIMEOUT / 3)
}

function stopHeartbeat() {
  window.clearInterval(hbTimer)
  window.clearInterval(watchdogTimer)
  hbTimer = undefined
  watchdogTimer = undefined
}

function scheduleReconnect() {
  if (manualClose || reconnectTimer) return
  const delay = Math.min(1000 * 2 ** retry++, MAX_RETRY_INTERVAL)
  reconnectTimer = window.setTimeout(() => {
    reconnectTimer = undefined
    connect()
  }, delay)
}

/** 退出登录时主动断开，并停止自动重连 */
export function disconnect() {
  manualClose = true
  connecting = false
  connected = false
  stopHeartbeat()
  window.clearTimeout(reconnectTimer)
  reconnectTimer = undefined
  if (socket) {
    try {
      socket.close()
    } catch {
      // ignore
    }
    socket = null
  }
}

/** 网络重连 / 页面重新可见时无条件重建，清除假连接状态 */
export function resume() {
  if (!getToken()) return
  stopHeartbeat()
  window.clearTimeout(reconnectTimer)
  reconnectTimer = undefined
  if (socket) {
    try {
      socket.close()
    } catch {
      // ignore
    }
    socket = null
  }
  connected = false
  connecting = false
  manualClose = false
  connect()
}

/** 供调试/状态展示使用 */
export function isConnected() {
  return connected
}
