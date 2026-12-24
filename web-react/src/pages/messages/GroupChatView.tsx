import { useEffect, useRef, useState } from 'react'
import { useLocation } from 'react-router-dom'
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
import { notifyChatUpdated, readActiveChat } from '@/utils/activeChat'
import { formatTime } from '@/utils/conversation'
import { showToast } from '@/utils/request'

export default function GroupChatView() {
  const location = useLocation()
  const state = location.state as ActiveChatTarget | null
  const saved = readActiveChat()
  const target = state?.type === 'GROUP' ? state : saved?.type === 'GROUP' ? saved : null

  const [messages, setMessages] = useState<ChatViewMessage[]>([])
  const [title, setTitle] = useState(target?.nickname || '群聊')
  const meRef = useRef({ id: 0, nickname: '我', avatar: '' })
  const usersMapRef = useRef<Record<string, UserBriefVO>>({})
  const tempSeq = useRef(0)
  const targetId = target?.id

  const fillUsers = async (rawList: GroupMessage[]) => {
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
  }

  const toViewItem = (raw: GroupMessage): ChatViewMessage => {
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
  }

  const loadReadCount = async (messageId: number) => {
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
  }

  useEffect(() => {
    if (!targetId) return
    let cancelled = false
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
          markGroupMessagesRead(targetId, lastId).catch(() => {})
          loadReadCount(lastId)
          notifyChatUpdated()
        }
      } catch {
        // 请求错误提示已由 request 统一处理
      }
    }
    load()
    return () => {
      cancelled = true
    }
  }, [targetId])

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
      const lastId = Number(saved.id)
      if (lastId > 0) {
        markGroupMessagesRead(target.id, lastId).catch(() => {})
        loadReadCount(lastId)
      }
      notifyChatUpdated()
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
      onSend={handleSend}
      onSendAudio={handleSendAudio}
      onSendImage={handleSendImage}
      onSendFile={handleSendFile}
    />
  )
}
