import { useCallback, useEffect, useRef, useState } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { FiMoreVertical } from 'react-icons/fi'
import {
  getCurrentUser,
  getPrivateMessages,
  getUserBriefs,
  markPrivateMessagesRead,
  removeFriend,
  sendPrivateMessage,
  uploadFileAttachment,
  uploadImage,
} from '@/api'
import ChatView from '@/components/ChatView'
import Modal from '@/components/Modal'
import type { PrivateMessage, SendPrivateMessagePayload } from '@/types/api'
import type { ActiveChatTarget, ChatViewMessage, RecordedAudio } from '@/types/chat'
import { clearActiveChat, readActiveChat } from '@/utils/activeChat'
import { formatTime } from '@/utils/conversation'
import { enterConversation, leaveConversation, loadAll } from '@/utils/messageStore'
import { showToast } from '@/utils/request'
import { onMessage } from '@/utils/ws'

export default function FriendChatView() {
  const location = useLocation()
  const navigate = useNavigate()
  const state = location.state as ActiveChatTarget | null
  const saved = readActiveChat()
  const target = state?.type === 'USER' ? state : saved?.type === 'USER' ? saved : null
  const targetId = target?.id

  const [messages, setMessages] = useState<ChatViewMessage[]>([])
  const [title, setTitle] = useState(target?.nickname || '好友')
  const [confirmDelete, setConfirmDelete] = useState(false)
  const meRef = useRef({ id: 0, nickname: '我', avatar: '' })
  const friendRef = useRef({ nickname: target?.nickname || '好友', avatar: target?.avatar || '' })
  const tempSeq = useRef(0)

  const toViewItem = useCallback((raw: PrivateMessage): ChatViewMessage => {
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
  }, [])

  // 拉取历史消息 + 告知全局当前打开的会话（命中此会话的实时消息不累加未读）
  useEffect(() => {
    if (!targetId) return
    let cancelled = false
    enterConversation('USER', targetId)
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
  }, [targetId, toViewItem])

  // 页面内部订阅当前私聊的实时消息与已读回执（全局只负责红点与会话列表）
  useEffect(() => {
    if (!targetId) return
    return onMessage((raw) => {
      if (!raw || raw.chatType !== 'USER') return
      if (raw.type === 'READ') {
        const data = raw.data
        if (!data || Number(data.toUserId) !== meRef.current.id || Number(data.fromUserId) !== targetId) return
        const lastMsgId = Number(data.lastMsgId) || 0
        setMessages((prev) =>
          prev.map((m) =>
            m.mine && Number(m.id) <= lastMsgId ? { ...m, status: 'READED' } : m,
          ),
        )
        return
      }
      if (raw.type !== 'CHAT' || !raw.data) return
      const data = raw.data
      if (data.id == null) return
      const fromId = Number(data.fromUserId)
      const toId = Number(data.toUserId)
      const relevant =
        (fromId === meRef.current.id && toId === targetId) ||
        (fromId === targetId && toId === meRef.current.id)
      if (!relevant || fromId === meRef.current.id) return
      setMessages((prev) =>
        prev.some((m) => Number(m.id) === Number(data.id)) ? prev : [...prev, toViewItem(data)],
      )
      markPrivateMessagesRead(targetId, Number(data.id)).catch(() => {})
      void loadAll()
    })
  }, [targetId, toViewItem])

  const handleDeleteFriend = async () => {
    if (!targetId) return
    try {
      await removeFriend(targetId)
      showToast('已删除好友')
      setConfirmDelete(false)
      leaveConversation()
      clearActiveChat()
      await loadAll()
      navigate('/messages', { replace: true })
    } catch {
      // 错误提示已由 request 统一处理
    }
  }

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
      void loadAll()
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
    <>
      <ChatView
        title={title}
        messages={messages}
        statusLabel={statusLabel}
        headerAction={
          <button
            type="button"
            className="header-icon-btn"
            title="更多"
            onClick={() => setConfirmDelete(true)}
          >
            <FiMoreVertical size={18} />
          </button>
        }
        onSend={handleSend}
        onSendAudio={handleSendAudio}
        onSendImage={handleSendImage}
        onSendFile={handleSendFile}
      />

      {confirmDelete && (
        <Modal
          title="删除好友"
          onClose={() => setConfirmDelete(false)}
          footer={
            <>
              <button type="button" className="btn-plain" onClick={() => setConfirmDelete(false)}>取消</button>
              <button type="button" className="btn-danger" onClick={() => void handleDeleteFriend()}>确认删除</button>
            </>
          }
        >
          <p className="confirm-text">删除后你们将互相移除好友关系，确定删除「{title}」吗？</p>
        </Modal>
      )}
    </>
  )
}
