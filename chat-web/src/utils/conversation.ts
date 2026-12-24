import type { ConversationItem, FriendVO, GroupInfoVO } from '@/types/api'

// 时间格式化：今天显示 时:分，昨天显示「昨天」，今年显示 M月D日，更早显示 年/月/日
const pad = (n: number) => (n < 10 ? '0' + n : '' + n)

export function formatTime(timeStr?: string | null): string {
  if (!timeStr) return ''
  const date = new Date(timeStr)
  if (isNaN(date.getTime())) return ''
  const now = new Date()
  const startOfToday = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime()
  const startOfDate = new Date(date.getFullYear(), date.getMonth(), date.getDate()).getTime()
  const diffDays = Math.round((startOfToday - startOfDate) / 86400000)
  if (diffDays <= 0) return `${pad(date.getHours())}:${pad(date.getMinutes())}`
  if (diffDays === 1) return '昨天'
  if (date.getFullYear() === now.getFullYear()) return `${date.getMonth() + 1}月${date.getDate()}日`
  return `${date.getFullYear()}年${date.getMonth() + 1}月${date.getDate()}日`
}

export function sortTime(timeStr?: string | null): number {
  if (!timeStr) return 0
  const t = new Date(timeStr).getTime()
  return isNaN(t) ? 0 : t
}

/** 群聊 GroupInfoVO + 好友 FriendVO -> 统一会话列表，按最后消息时间倒序 */
export function buildConversations(
  groups: GroupInfoVO[] = [],
  friends: FriendVO[] = [],
): ConversationItem[] {
  const groupItems: ConversationItem[] = (groups || []).map((g) => ({
    id: g.id,
    type: 'GROUP',
    nickname: g.groupName,
    avatar: '',
    lastMessage: g.lastMessage || '',
    time: formatTime(g.lastMessageTime),
    sort: sortTime(g.lastMessageTime),
    unread: g.unreadCount || 0,
  }))

  const friendItems: ConversationItem[] = (friends || []).map((f) => ({
    id: f.friendId,
    type: 'USER',
    nickname: f.nickname,
    avatar: f.avatar || '',
    lastMessage: f.lastMessage || '',
    time: formatTime(f.lastMessageTime),
    sort: sortTime(f.lastMessageTime),
    unread: f.unreadCount || 0,
    lastMsgStatus: f.lastMessageStatus,
  }))

  return [...groupItems, ...friendItems].sort((a, b) => b.sort - a.sort)
}
