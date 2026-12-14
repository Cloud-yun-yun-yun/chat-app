import { WS_BASE } from './env.js'

let socketTask = null
let connected = false
let connecting = false // 正在建立连接，防止重复发起
let manualClose = false // 手动断开标记（退出登录后不再自动重连）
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
    // 已连接或正在建立连接，不重复创建
    if (connected || connecting) return
    const token = uni.getStorageSync('token')
    if (!token) return

    // 一次新的建连请求：重新开放自动重连（退出登录后再次登录的场景）
    manualClose = false
    connecting = true
    let task = null
    try {
        // 关键：H5 平台上 uni.connectSocket 只有传入 success/complete 回调才返回 SocketTask，
        // 否则返回 Promise，导致 onOpen/onClose 等事件无法注册（连接虽建、心跳不发、消息被拦）。
        task = uni.connectSocket({
            url: `${WS_BASE}/ws/chat?token=${token}`,
            complete: () => {},
        })
    } catch (e) {
        console.warn('WebSocket connect fail', e)
        connecting = false
        return
    }
    // 防御：确认拿到的是可注册事件的 SocketTask（老年份 / 特殊平台兜底）
    if (!task || typeof task.onOpen !== 'function') {
        console.warn('uni.connectSocket 未返回 SocketTask，本次建连作废', task)
        connecting = false
        return
    }
    socketTask = task

    socketTask.onOpen(() => {
        connected = true
        connecting = false
        retry = 0
        lastBeatAt = Date.now()
        // 立刻打一条 PING：让服务端第一时间把本连接写入在线表。
        // 否则要等 25s 后的第一条心跳，这期间别人发给本用户的消息会被静默丢弃。
        setTimeout(() => {
            if (connected) send({ type: 'PING' })
        }, 50)
        startHeartbeat()
    })

    socketTask.onMessage((res) => {
        // 任何消息都刷新活跃时间（PONG 也算），收到即证明连接活着
        lastBeatAt = Date.now()
        dispatch(res.data)
    })

    socketTask.onClose(() => {
        // 只处理当前活跃连接的关闭事件。
        // resume()/disconnect() 会换掉 socketTask，旧连接的 onClose 若延迟到
        // 新连接建立之后才触发，不能让它把新的 connected 状态改回去。
        if (socketTask !== task) return
        connected = false
        connecting = false
        stopHeartbeat()
        // 主动断开（退出登录）后不再自动重连
        if (manualClose) return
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

// 页面订阅：chat-view / message 各自注册回调，返回取消函数
export function onMessage(fn) {
    handlers.add(fn)
    return () => handlers.delete(fn)
}

// 发送：统一信封，必须 JSON 序列化
export function send(obj) {
    if (!connected || !socketTask) return
    console.log('send', obj)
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
    // 已主动断开（退出登录）时不再重连
    if (manualClose) return
    if (reconnectTimer) return
    const delay = Math.min(1000 * 2 ** retry++, MAX_RETRY_INTERVAL)
    reconnectTimer = setTimeout(() => {
        reconnectTimer = null
        connect()
    }, delay)
}

// 主动断开（退出登录/离开页面时调用），并清空心跳与重连
export function disconnect() {
    manualClose = true
    connecting = false
    connected = false
    stopHeartbeat()
    if (reconnectTimer) {
        clearTimeout(reconnectTimer)
        reconnectTimer = null
    }
    if (socketTask) {
        try { socketTask.close() } catch (e) {}
        socketTask = null
    }
}

// 应用从后台回到前台时调用（App.vue 的 onShow）。
// 手机切后台会冻结 JS 线程，心跳定时器停摆，WebSocket 被系统/NAT 断开，
// 但 onClose 回调往往不会执行，导致 connected 停留在 true 形成"假连接"，
// 之后 connect() 会被 `if (connected || connecting) return` 挡掉而永不重连，
// 服务端也就不会重新打印"用户上线"。
// 这里无条件清掉旧连接与陈旧状态后重建，保证前后端在线状态一致。
export function resume() {
    const token = uni.getStorageSync('token')
    if (!token) return // 未登录（或已退出登录）不做任何事

    stopHeartbeat()
    if (reconnectTimer) {
        clearTimeout(reconnectTimer)
        reconnectTimer = null
    }
    if (socketTask) {
        try { socketTask.close() } catch (e) {}
        socketTask = null
    }
    connected = false
    connecting = false
    manualClose = false
    connect()
}