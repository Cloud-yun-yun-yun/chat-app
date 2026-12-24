import { useCallback, useEffect, useRef, useState } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { FiMoreHorizontal } from 'react-icons/fi'
import {
  getCurrentUser,
  getGroupDetail,
  getGroupMessages,
  getGroupReadCount,
  getUserBriefs,
  markGroupMessagesRead,
  sendGroupMessage,
  uploadFileAttachment,
  uploadImage,
} from '@/api'
import ChatView from '@/components/ChatView'
import type { GroupMessage, SendGroupMessagePayload, UserBriefVO } from '@/types/api'
import type { ActiveChatTarget, ChatViewMessage, RecordedAudio } from '@/types/chat'
import { readActiveChat } from '@/utils/activeChat'
import { formatTime } from '@/utils/conversation'
import { enterConversation, leaveConversation, loadAll } from '@/utils/messageStore'
import { showToast } from '@/utils/request'
import { onMessage } from '@/utils/ws'

export default function GroupChatView() {
  const location = useLocation()
  const navigate = useNavigate()
  const state = location.state as ActiveChatTarget | null
  const saved = readActiveChat()
  const target = state?.type === 'GROUP' ? state : saved?.type === 'GROUP' ? saved : null
  const targetId = target?.id

  const [messages, setMessages] = useState<ChatViewMessage[]>([])
  const [title, setTitle] = useState(target?.nickname || '群聊')
  const meRef = useRef({ id: 0, nickname: '我', avatar: '' })
  const usersMapRef = useRef<Record<string, UserBriefVO>>({})
  const lastMsgIdRef = useRef(0)
  const tempSeq = useRef(0)

  const fillUsers = useCallback(async (rawList: GroupMessage[]) => {
    const ids = [...new Set(rawList.map((m) => m.senderId))].filter(
      (id) => id && !usersMapRef.current[String(id)],
    )
    if (ids.length === 0) return
    try {
      const briefMap = await getUserBriefs(ids)
      usersMapRef.current = { ...usersMapRef.current, ...briefMap }
    } catch {
      // 补全失败时保留发送者名兜底
    }
  }, [])

  const toViewItem = useCallback((raw: GroupMessage): ChatViewMessage => {
    const user = usersMapRef.current[String(raw.senderId)]
    const mine = Number(raw.senderId) === meRef.current.id
    return {
      id: raw.id,
      mine,
      nickname: raw.senderName || user?.nickname || '成员',
      avatar: user?.avatar || '',
      content: raw.content,
      msgType: raw.msgType || 'TEXT',
      audio: raw.audio,
      audioDuration: raw.audioDuration,
      image: raw.image,
      fileName: raw.fileName,
      file: raw.file,
      fileSize: raw.fileSize,
      time: formatTime(raw.createTime),
      readCount: raw.readCount,
    }
  }, [])

  const loadReadCount = useCallback(async (messageId: number) => {
    if (!targetId || !messageId) return
    try {
      const vo = await getGroupReadCount(targetId, messageId)
      if (vo?.messageId != null) {
        setMessages((prev) =>
          prev.map((m) =>
            Number(m.id) === Number(vo.messageId) ? { ...m, readCount: vo.readCount ?? 0 } : m,
          ),
        )
      }
    } catch {
      // 错误提示已由 request 统一处理
    }
  }, [targetId])

  useEffect(() => {
    if (!targetId) return
    let cancelled = false
    enterConversation('GROUP', targetId)
    const load = async () => {
      try {
        const [me, detail, rawList] = await Promise.all([
          getCurrentUser(),
          getGroupDetail(targetId),
          getGroupMessages(targetId),
        ])
        if (cancelled) return
        meRef.current = { id: me.id, nickname: me.nickname, avatar: me.avatar || '' }
        setTitle(detail?.groupName || target?.nickname || '群聊')
        await fillUsers(rawList)
        if (cancelled) return
        setMessages(rawList.map(toViewItem))

        const lastId = rawList.reduce((max, r) => Math.max(max, Number(r.id) || 0), 0)
        if (lastId > 0) {
          lastMsgIdRef.current = lastId
          markGroupMessagesRead(targetId, lastId).catch(() => {})
          void loadReadCount(lastId)
          void loadAll()
        }
      } catch {
        // 请求错误提示已由 request 统一处理
      }
    }
    void load()
    return () => {
      cancelled = true
      leaveConversation()
    }
  }, [targetId, fillUsers, toViewItem, loadReadCount])

  // 页面内部订阅当前群的实时消息与已读事件（全局只负责红点与会话列表）
  useEffect(() => {
    if (!targetId) return
    return onMessage((raw) => {
      if (!raw || raw.chatType !== 'GROUP') return
      if (raw.type === 'READ') {
        if (Number(raw.data?.groupId) === targetId) void loadReadCount(lastMsgIdRef.current)
        return
      }
      if (raw.type !== 'CHAT' || !raw.data || raw.data.id == null) return
      const data = raw.data
      if (Number(data.groupId) !== targetId) return
      // 自己发出的消息由乐观插入 + HTTP 响应替换，忽略 WS 推回避免重复
      if (Number(data.senderId) === meRef.current.id) return
      void fillUsers([data]).then(() => {
        setMessages((prev) =>
          prev.some((m) => Number(m.id) === Number(data.id)) ? prev : [...prev, toViewItem(data)],
        )
      })
      lastMsgIdRef.current = Number(data.id)
      markGroupMessagesRead(targetId, lastMsgIdRef.current).catch(() => {})
      void loadReadCount(lastMsgIdRef.current)
      void loadAll()
    })
  }, [targetId, fillUsers, toViewItem, loadReadCount])

  if (!target) {
    return <div className="chat-empty">请从会话列表选择会话</div>
  }

  const makeTempId = () => `tmp-${Date.now()}-${tempSeq.current++}`
  const pushTemp = (msg: ChatViewMessage) => setMessages((prev) => [...prev, msg])
  const replaceTemp = (tempId: string, real: ChatViewMessage) =>
    setMessages((prev) =>
      prev.filter((m) => m.id !== real.id || m.id === tempId).map((m) => (m.id === tempId ? real : m)),
    )
  const removeTemp = (tempId: string) => setMessages((prev) => prev.filter((m) => m.id !== tempId))

  const advanceReadCursor = (messageId: number) => {
    if (!(messageId > 0)) return
    lastMsgIdRef.current = messageId
    markGroupMessagesRead(target.id, messageId).catch(() => {})
    void loadReadCount(messageId)
  }

  const send = async (payload: SendGroupMessagePayload, optimistic: Partial<ChatViewMessage>, previewUrl?: string) => {
    const tempId = makeTempId()
    pushTemp({
      id: tempId,
      mine: true,
      avatar: meRef.current.avatar,
      nickname: meRef.current.nickname,
      content: null,
      msgType: 'TEXT',
      time: formatTime(new Date().toISOString()),
      ...optimistic,
    })
    try {
      const saved = await sendGroupMessage(payload)
      await fillUsers([saved])
      replaceTemp(tempId, toViewItem(saved))
      advanceReadCursor(Number(saved.id))
      void loadAll()
    } catch {
      removeTemp(tempId)
      showToast('发送失败，请稍后重试')
    } finally {
      if (previewUrl) URL.revokeObjectURL(previewUrl)
    }
  }

  const handleSend = (content: string) =>
    send({ groupId: target.id, content }, { content })

  const handleSendAudio = ({ key, duration }: RecordedAudio) =>
    send(
      { groupId: target.id, msgType: 'AUDIO', audio: key, audioDuration: duration },
      { msgType: 'AUDIO', audio: key, audioDuration: duration },
    )

  const handleSendImage = async (file: File) => {
    const previewUrl = URL.createObjectURL(file)
    try {
      const { key } = await uploadImage(file)
      await send(
        { groupId: target.id, msgType: 'IMAGE', image: key },
        { msgType: 'IMAGE', image: previewUrl },
        previewUrl,
      )
    } catch {
      URL.revokeObjectURL(previewUrl)
      showToast('发送失败，请稍后重试')
    }
  }

  const handleSendFile = async (file: File) => {
    const previewUrl = URL.createObjectURL(file)
    try {
      const { key } = await uploadFileAttachment(file)
      await send(
        {
          groupId: target.id,
          msgType: 'FILE',
          file: key,
          fileName: file.name,
          fileSize: file.size,
        },
        { msgType: 'FILE', file: previewUrl, fileName: file.name, fileSize: file.size },
        previewUrl,
      )
    } catch {
      URL.revokeObjectURL(previewUrl)
      showToast('发送失败，请稍后重试')
    }
  }

  const latestMine = [...messages].reverse().find((m) => m.mine)
  const readCountLabel = latestMine?.readCount ? `${latestMine.readCount}人已读` : ''

  return (
    <ChatView
      title={title}
      messages={messages}
      showNickname
      readCountLabel={readCountLabel}
      headerAction={
        <button
          type="button"
          className="header-icon-btn"
          title="群聊详情"
          onClick={() => navigate('/messages/group/detail', { state: target })}
        >
          <FiMoreHorizontal size={18} />
        </button>
      }
      onSend={handleSend}
      onSendAudio={handleSendAudio}
      onSendImage={handleSendImage}
      onSendFile={handleSendFile}
    />
  )
}
