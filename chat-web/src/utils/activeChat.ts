import type { ActiveChatTarget } from '@/types/chat'

const STORAGE_KEY = 'web_chat_active'
export const CHAT_UPDATED_EVENT = 'chat:updated'

/** 保存当前会话目标，供刷新后恢复（地址栏不出现数字 id） */
export function saveActiveChat(target: ActiveChatTarget) {
  sessionStorage.setItem(STORAGE_KEY, JSON.stringify(target))
}

export function readActiveChat(): ActiveChatTarget | null {
  try {
    const raw = sessionStorage.getItem(STORAGE_KEY)
    return raw ? (JSON.parse(raw) as ActiveChatTarget) : null
  } catch {
    return null
  }
}

export function clearActiveChat() {
  sessionStorage.removeItem(STORAGE_KEY)
}

/** 通知会话列表刷新最新消息 / 未读 */
export function notifyChatUpdated() {
  window.dispatchEvent(new Event(CHAT_UPDATED_EVENT))
}
