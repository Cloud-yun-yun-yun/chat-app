import type { MessageStatus, MessageType } from '@/types/api'

/** 归一化后的聊天消息（供 MessageBubble / ChatView 渲染） */
export interface ChatViewMessage {
  id: number | string
  mine: boolean
  avatar: string
  nickname: string
  content: string | null
  msgType: MessageType | string
  audio?: string | null
  audioDuration?: number | null
  image?: string | null
  fileName?: string | null
  file?: string | null
  fileSize?: number | null
  time: string
  status?: MessageStatus | string | null
  readCount?: number | null
}

/** 录音并上传后的结果 */
export interface RecordedAudio {
  key: string
  url: string
  duration: number
}

/** 当前打开的会话目标：通过 history.state / sessionStorage 传递，地址栏不暴露数字 id */
export interface ActiveChatTarget {
  type: 'GROUP' | 'USER'
  id: number
  nickname: string
  avatar?: string
}
