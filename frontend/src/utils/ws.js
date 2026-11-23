import { Client } from '@stomp/stompjs'

// 后端 WebSocket 地址：本地开发直连 8081（与 vite 代理 /api 的后端一致）
// 部署上线时改成你的线上 wss:// 地址
const WS_BASE = 'ws://localhost:8081/chat'

let client = null
let connected = false
let everConnected = false
let waiters = []

// destination -> { stompSub, handlers: Set<fn> }
const topics = new Map()

const wsUrl = () => {
  const token = uni.getStorageSync('token') || ''
  return `${WS_BASE}?token=${token}`
}

const flushWaiters = (ok, err) => {
  const list = waiters
  waiters = []
  list.forEach((w) => {
    clearTimeout(w.timer)
    if (ok) {
      w.resolve()
    } else {
      w.reject(err)
    }
  })
}

// 用 uni.connectSocket 包装成符合 STOMP 客户端要求的 WebSocket 对象
const socketFactory = () => {
  const task = uni.connectSocket({ url: wsUrl(), complete: () => {} })
  let readyState = 0 // 0 连接中 1 已连接 3 已关闭
  const socket = {
    get readyState() {
      return readyState
    },
    send(data) {
      task.send({ data })
    },
    close(code, reason) {
      task.close({ code: code || 1000, reason: reason || '' })
    },
  }
  task.onOpen(() => {
    readyState = 1
    if (socket.onopen) socket.onopen({})
  })
  task.onMessage((res) => {
    if (socket.onmessage) socket.onmessage({ data: res.data })
  })
  task.onClose(() => {
    readyState = 3
    if (socket.onclose) socket.onclose({ code: 1006, reason: '' })
  })
  task.onError((err) => {
    if (socket.onerror) socket.onerror(err)
  })
  return socket
}

// 为某个 topic 挂上底层订阅（连接就绪后才会真正 subscribe）
const attachSubscription = (destination, entry) => {
  if (!client || !client.connected || entry.stompSub) return
  entry.stompSub = client.subscribe(destination, (frame) => {
    let msg = null
    try {
      msg = JSON.parse(frame.body)
    } catch (e) {
      return
    }
    entry.handlers.forEach((h) => {
      try {
        h(msg)
      } catch (e) {}
    })
  })
}

/**
 * 建立（或等待）全局 WebSocket 连接。
 * 幂等：已连接直接 resolve；连接中排队等待；断线自动重连。
 * 兜底：连接超过 10s 未建立会拒绝，避免页面永久挂起。
 */
export function connect() {
  if (connected) return Promise.resolve()
  return new Promise((resolve, reject) => {
    const waiter = { resolve, reject }
    waiter.timer = setTimeout(() => {
      const idx = waiters.indexOf(waiter)
      if (idx >= 0) waiters.splice(idx, 1)
      reject(new Error('连接超时，请稍后重试'))
    }, 10000)
    waiters.push(waiter)
    if (client) return // 已有激活中的客户端，等待其连接回调
    client = new Client({
      webSocketFactory: socketFactory,
      reconnectDelay: 3000,
      heartbeatIncoming: 10000,
      heartbeatOutgoing: 10000,
      debug: () => {},
      onConnect: () => {
        connected = true
        everConnected = true
        // 重连成功后恢复所有已注册的订阅
        topics.forEach((entry, destination) => attachSubscription(destination, entry))
        flushWaiters(true)
      },
      onWebSocketClose: () => {
        connected = false
        // 从未成功连上过就断开：多半是握手/鉴权失败，不要无限静默重连，让调用方收到错误
        if (!everConnected) {
          client = null
          flushWaiters(false, new Error('连接失败，请确认已登录'))
        }
      },
      onStompError: (frame) => {
        const msg = (frame.headers && frame.headers.message) || '连接发生错误'
        uni.showToast({ title: msg, icon: 'none' })
        flushWaiters(false, new Error(msg))
      },
    })
    client.activate()
  })
}

/**
 * 订阅某个 destination。
 * 同一 destination 底层只订阅一次，支持多个回调；返回退订函数。
 */
export function subscribe(destination, handler) {
  let entry = topics.get(destination)
  if (!entry) {
    entry = { stompSub: null, handlers: new Set() }
    topics.set(destination, entry)
  }
  entry.handlers.add(handler)
  attachSubscription(destination, entry)
  return () => {
    entry.handlers.delete(handler)
    if (entry.handlers.size === 0) {
      if (entry.stompSub) {
        try {
          entry.stompSub.unsubscribe()
        } catch (e) {}
        entry.stompSub = null
      }
      topics.delete(destination)
    }
  }
}

export const subscribeGroup = (groupId, handler) =>
  subscribe(`/topic/group/${groupId}`, handler)

/**
 * 通过 STOMP 向后端发送消息（自动确保连接已建立）
 */
export function sendTo(destination, body) {
  return connect().then(() => {
    if (!client || !client.connected) {
      throw new Error('not connected')
    }
    client.publish({ destination, body: JSON.stringify(body) })
  })
}

// 发送群消息：后端 /app/chat/send
export const sendGroupMessage = (groupId, content) =>
  sendTo('/app/chat/send', { groupId, content })

// 主动断开（如退出登录时调用）：彻底清空连接与所有订阅，准备下次登录重新订阅
export function disconnect() {
  if (client) {
    try {
      client.deactivate()
    } catch (e) {}
  }
  client = null
  connected = false
  everConnected = false
  flushWaiters(false, new Error('已断开连接'))
  topics.clear()
}