import { useEffect, useRef, useState } from 'react'
import { useLocation } from 'react-router-dom'
import {
  getCurrentUser,
  getPrivateMessages,
  getUserBriefs,
  markPrivateMessagesRead,
  sendPrivateMessage,
  uploadFileAttachment,
  uploadImage,
} from '@/api'
import ChatView from '@/components/ChatView'
import type { PrivateMessage, SendPrivateMessagePayload } from '@/types/api'
import type { ActiveChatTarget, ChatViewMessage, RecordedAudio } from '@/types/chat'
import { notifyChatUpdated, readActiveChat } from '@/utils/activeChat'
import { formatTime } from '@/utils/conversation'
import { showToast } from '@/utils/request'

export default function FriendChatView() {
  const location = useLocation()
  const state = location.state as ActiveChatTarget | null
  const saved = readActiveChat()
  const target = state?.type === 'USER' ? state : saved?.type === 'USER' ? saved : null

  const [messages, setMessages] = useState<ChatViewMessage[]>([])
  const [title, setTitle] = useState(target?.nickname || '好友')
  const meRef = useRef({ id: 0, nickname: '我', avatar: '' })
  const friendRef = useRef({ nickname: target?.nickname || '好友', avatar: target?.avatar || '' })
  const tempSeq = useRef(0)
  const targetId = target?.id

  const toViewItem = (raw: PrivateMessage): ChatViewMessage => {
    const mine = Number(raw.fromUserId) === meRef.current.id
    return {
      id: raw.id,
      mine,
      avatar: mine ? meRef.current.avatar : friendRef.current.avatar,
      nickname: mine ? meRef.current.nickname : friendRef.current.nickname,
      content: raw.content,
      msgType: raw.msgType || 'TEXT',
      audio: raw.audio,
      audioDuration: raw.audioDuration,
      image: raw.image,
      fileName: raw.fileName,
      file: raw.file,
      fileSize: raw.fileSize,
      time: formatTime(raw.createTime),
      status: raw.status,
    }
  }

  useEffect(() => {
    if (!targetId) return
    let cancelled = false
    const load = async () => {
      try {
        const [me, briefMap, rawList] = await Promise.all([
          getCurrentUser(),
          getUserBriefs([targetId]),
          getPrivateMessages(targetId),
        ])
        if (cancelled) return
        const brief = briefMap?.[String(targetId)] || briefMap?.[targetId]
        meRef.current = { id: me.id, nickname: me.nickname, avatar: me.avatar || '' }
        friendRef.current = {
          nickname: brief?.nickname || target?.nickname || '好友',
          avatar: brief?.avatar || target?.avatar || '',
        }
        setTitle(friendRef.current.nickname)
        setMessages(rawList.map(toViewItem))

        const lastInboundId = rawList
          .filter((r) => Number(r.fromUserId) !== me.id)
          .reduce((max, r) => Math.max(max, Number(r.id) || 0), 0)
        if (lastInboundId > 0) {
          markPrivateMessagesRead(targetId, lastInboundId).catch(() => {})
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

  const send = async (payload: SendPrivateMessagePayload, optimistic: Partial<ChatViewMessage>, previewUrl?: string) => {
    const tempId = makeTempId()
    pushTemp({
      id: tempId,
      mine: true,
      avatar: meRef.current.avatar,
      nickname: meRef.current.nickname,
      content: null,
      msgType: 'TEXT',
      time: formatTime(new Date().toISOString()),
      status: 'DELIVERED',
      ...optimistic,
    })
    try {
      const saved = await sendPrivateMessage(payload)
      replaceTemp(tempId, toViewItem(saved))
      notifyChatUpdated()
    } catch {
      removeTemp(tempId)
      showToast('发送失败，请稍后重试')
    } finally {
      if (previewUrl) URL.revokeObjectURL(previewUrl)
    }
  }

  const handleSend = (content: string) =>
    send({ toUserId: target.id, content }, { content })

  const handleSendAudio = ({ key, duration }: RecordedAudio) =>
    send(
      { toUserId: target.id, msgType: 'AUDIO', audio: key, audioDuration: duration },
      { msgType: 'AUDIO', audio: key, audioDuration: duration },
    )

  const handleSendImage = async (file: File) => {
    const previewUrl = URL.createObjectURL(file)
    try {
      const { key } = await uploadImage(file)
      await send(
        { toUserId: target.id, msgType: 'IMAGE', image: key },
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
          toUserId: target.id,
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
  const statusLabel =
    latestMine?.status === 'READED' ? '已读' : latestMine?.status === 'DELIVERED' ? '已送达' : ''

  return (
    <ChatView
      title={title}
      messages={messages}
      statusLabel={statusLabel}
      onSend={handleSend}
      onSendAudio={handleSendAudio}
      onSendImage={handleSendImage}
      onSendFile={handleSendFile}
    />
  )
}
