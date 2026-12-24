import { useEffect, useRef, useState } from 'react'
import { Outlet, useLocation, useNavigate } from 'react-router-dom'
import { FiPlus } from 'react-icons/fi'
import { createGroup, joinGroup } from '@/api'
import AddFriendModal from '@/components/AddFriendModal'
import Avatar from '@/components/Avatar'
import Modal from '@/components/Modal'
import type { ConversationItem } from '@/types/api'
import type { ActiveChatTarget } from '@/types/chat'
import { readActiveChat, saveActiveChat } from '@/utils/activeChat'
import { loadAll, markConversationRead, useMessageStore } from '@/utils/messageStore'
import { showToast } from '@/utils/request'

type ActionType = 'addFriend' | 'joinGroup' | 'createGroup' | null

// 消息页：中间栏是会话列表（来自全局消息 store），右侧栏由子路由渲染
export default function MessagesLayout() {
  const { conversations } = useMessageStore()
  const [menuOpen, setMenuOpen] = useState(false)
  const [action, setAction] = useState<ActionType>(null)
  const [inputValue, setInputValue] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const menuRef = useRef<HTMLDivElement>(null)
  const navigate = useNavigate()
  const location = useLocation()
  const locationState = location.state as ActiveChatTarget | null
  const activeTarget = locationState?.id ? locationState : readActiveChat()

  // 点击空白处关闭右上角菜单
  useEffect(() => {
    if (!menuOpen) return
    const onDocClick = (e: MouseEvent) => {
      if (menuRef.current && !menuRef.current.contains(e.target as Node)) setMenuOpen(false)
    }
    document.addEventListener('mousedown', onDocClick)
    return () => document.removeEventListener('mousedown', onDocClick)
  }, [menuOpen])

  const openAction = (type: ActionType) => {
    setMenuOpen(false)
    setInputValue('')
    setAction(type)
  }

  const submitGroupAction = async () => {
    const value = inputValue.trim()
    if (!value) {
      showToast(action === 'joinGroup' ? '邀请码不能为空' : '群聊名称不能为空')
      return
    }
    setSubmitting(true)
    try {
      if (action === 'joinGroup') {
        await joinGroup(value)
        showToast('加入成功')
      } else if (action === 'createGroup') {
        await createGroup(value)
        showToast('创建成功')
      }
      await loadAll()
      setAction(null)
    } catch {
      // 错误提示已由 request 统一处理
    } finally {
      setSubmitting(false)
    }
  }

  // 地址栏只保留 /messages/user 或 /messages/group，会话 id 通过 state + sessionStorage 传递
  const openChat = (item: ConversationItem) => {
    markConversationRead(item.type, item.id)
    const target: ActiveChatTarget = {
      type: item.type,
      id: item.id,
      nickname: item.nickname,
      avatar: item.avatar,
    }
    saveActiveChat(target)
    navigate(item.type === 'GROUP' ? '/messages/group' : '/messages/user', { state: target })
  }

  return (
    <div className="split-pane">
      <aside className="pane pane-list">
        <div className="pane-title pane-title-row">
          <span>消息</span>
          <div className="popover-wrap" ref={menuRef}>
            <button
              type="button"
              className="title-action"
              title="添加好友 / 加群 / 建群"
              onClick={() => setMenuOpen((v) => !v)}
            >
              <FiPlus size={18} />
            </button>
            {menuOpen && (
              <div className="popover-menu">
                <button type="button" onClick={() => openAction('addFriend')}>添加好友</button>
                <button type="button" onClick={() => openAction('joinGroup')}>加入群聊</button>
                <button type="button" onClick={() => openAction('createGroup')}>新建群聊</button>
              </div>
            )}
          </div>
        </div>

        <div className="conversation-list">
          {conversations.length === 0 ? (
            <div className="empty-tip">暂无会话，点右上角 + 添加好友或新建群聊</div>
          ) : (
            conversations.map(({ id, type, nickname, avatar, lastMessage, time, unread, lastMsgStatus }) => {
              const isActive = activeTarget?.type === type && Number(activeTarget?.id) === Number(id)
              return (
                <button
                  type="button"
                  key={`${type}-${id}`}
                  className={`conversation-item${isActive ? ' is-active' : ''}`}
                  onClick={() => openChat({ id, type, nickname, avatar, lastMessage, time, sort: 0, unread, lastMsgStatus })}
                >
                  <Avatar name={nickname} avatar={avatar} size={44} isGroup={type === 'GROUP'} />
                  <div className="conversation-main">
                    <div className="conversation-top">
                      <span className="conversation-name">{nickname}</span>
                      <span className={`conversation-tag ${type === 'GROUP' ? 'tag-group' : 'tag-user'}`}>
                        {type === 'GROUP' ? '群聊' : '私聊'}
                      </span>
                    </div>
                    <div className="conversation-preview">
                      <span className="conversation-last">{lastMessage || '暂无消息'}</span>
                      {type === 'USER' && lastMsgStatus != null && (
                        <span
                          className={`conversation-status ${
                            lastMsgStatus === 'READED' ? 'status-read' : 'status-unread'
                          }`}
                        >
                          {lastMsgStatus === 'READED' ? '已读' : '未读'}
                        </span>
                      )}
                    </div>
                  </div>
                  <div className="conversation-side">
                    <span className="conversation-time">{time}</span>
                    {unread > 0 && <span className="unread-badge">{unread > 99 ? '99+' : unread}</span>}
                  </div>
                </button>
              )
            })
          )}
        </div>
      </aside>

      <section className="pane pane-detail">
        <Outlet />
      </section>

      {action === 'addFriend' && (
        <AddFriendModal onClose={() => setAction(null)} onSuccess={() => void loadAll()} />
      )}

      {(action === 'joinGroup' || action === 'createGroup') && (
        <Modal
          title={action === 'joinGroup' ? '加入群聊' : '新建群聊'}
          onClose={() => setAction(null)}
          footer={
            <>
              <button type="button" className="btn-plain" onClick={() => setAction(null)}>取消</button>
              <button type="button" className="btn-primary" disabled={submitting} onClick={() => void submitGroupAction()}>
                {submitting ? '处理中...' : '确定'}
              </button>
            </>
          }
        >
          <input
            className="form-input"
            autoFocus
            maxLength={action === 'joinGroup' ? 16 : 30}
            placeholder={action === 'joinGroup' ? '请输入邀请码' : '请输入群聊名称'}
            value={inputValue}
            onChange={(e) => setInputValue(e.target.value)}
            onKeyDown={(e) => e.key === 'Enter' && void submitGroupAction()}
          />
        </Modal>
      )}
    </div>
  )
}
