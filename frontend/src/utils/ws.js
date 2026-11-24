let socketTask = null
let connected = false
let reconnectTimer = null
const handlers = new Set()
let hbTimer = null
let watchdogTimer = null
let retry = 0
let lastBeatAt = 0 // 最后一次收到任何消息的时间戳，用于假死检测

// 心跳契约（与后端 ChatHandler 对齐）
const PING_INTERVAL = 25000 // 每 25s 发一次 ping
const PONG_TIMEOUT = 30000 // 超过 30s 未收到任何报文，判定连接假死
const MAX_RETRY_INTERVAL = 30000 // 重连上限 30s

export function connect() {
    const token = uni.getStorageSync('token')
    if (!token) return

    socketTask = uni.connectSocket({
        url: `ws://localhost:8081/ws/chat?token=${token}`, // 开发环境直连后端
    })

    socketTask.onOpen(() => {
        connected = true
        retry = 0
        lastBeatAt = Date.now()
        startHeartbeat()
    })

    socketTask.onMessage((res) => {
        // 任何消息都刷新活跃时间（PONG 也算），收到即证明连接活着
        lastBeatAt = Date.now()
        dispatch(res.data)
    })

    socketTask.onClose(() => {
        connected = false
        stopHeartbeat()
        scheduleReconnect()
    })

    socketTask.onError((err) => {
        // 部分平台 error 后还会触发 close，重连统一交给 close 处理，这里不重复
        console.warn('WebSocket error', err)
    })
}

// 收到的 JSON 字符串分发到所有订阅回调
function dispatch(raw) {
    let msg
    try {
        msg = JSON.parse(raw)
    } catch (e) {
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

// 页面订阅：chatView / message 各自注册回调，返回取消函数
export function onMessage(fn) {
    handlers.add(fn)
    return () => handlers.delete(fn)
}

// 发送：统一信封，必须 JSON 序列化
export function send(obj) {
    if (!connected || !socketTask) return
    socketTask.send({ data: JSON.stringify(obj) })
}

// 定时发 ping + 假死看门狗：超过 PONG_TIMEOUT 没收到任何消息，主动断开让 close 触发重连
function startHeartbeat() {
    stopHeartbeat()

    hbTimer = setInterval(() => {
        if (!connected) return
        send({ type: 'PING' })
    }, PING_INTERVAL)

    watchdogTimer = setInterval(() => {
        if (!connected) return
        if (Date.now() - lastBeatAt > PONG_TIMEOUT) {
            console.warn('WebSocket heartbeat timeout, force close')
            socketTask.close()
        }
    }, PONG_TIMEOUT / 3)
}

function stopHeartbeat() {
    clearInterval(hbTimer)
    hbTimer = null
    clearInterval(watchdogTimer)
    watchdogTimer = null
}

// 指数退避重连：1s -> 2s -> 4s ... 封顶 30s
function scheduleReconnect() {
    if (reconnectTimer) return
    const delay = Math.min(1000 * 2 ** retry++, MAX_RETRY_INTERVAL)
    reconnectTimer = setTimeout(() => {
        reconnectTimer = null
        connect()
    }, delay)
}

// 主动断开（退出登录/离开页面时调用），并清空心跳与重连
export function disconnect() {
    stopHeartbeat()
    if (reconnectTimer) {
        clearTimeout(reconnectTimer)
        reconnectTimer = null
    }
    if (socketTask) {
        socketTask.close()
        socketTask = null
    }
    connected = false
}