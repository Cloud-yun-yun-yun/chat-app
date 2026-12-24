import { useCallback, useEffect, useState } from 'react'
import { Outlet, useLocation, useNavigate } from 'react-router-dom'
import { getMyGroups, listFriends } from '@/api'
import Avatar from '@/components/Avatar'
import type { ConversationItem } from '@/types/api'
import type { ActiveChatTarget } from '@/types/chat'
import { CHAT_UPDATED_EVENT, readActiveChat, saveActiveChat } from '@/utils/activeChat'
import { buildConversations } from '@/utils/conversation'

// 消息页：中间栏是会话列表，右侧栏由子路由渲染
export default function MessagesLayout() {
  const [conversations, setConversations] = useState<ConversationItem[]>([])
  const navigate = useNavigate()
  const location = useLocation()
  const locationState = location.state as ActiveChatTarget | null
  const activeTarget = locationState?.id ? locationState : readActiveChat()

  const load = useCallback(async () => {
    try {
      const [groups, friends] = await Promise.all([getMyGroups(), listFriends()])
      setConversations(buildConversations(groups, friends))
    } catch {
      // 请求错误提示已由 request 统一处理
    }
  }, [])

  useEffect(() => {
    void load()
    window.addEventListener(CHAT_UPDATED_EVENT, load)
    return () => window.removeEventListener(CHAT_UPDATED_EVENT, load)
  }, [load])

  // 地址栏只保留 /messages/user 或 /messages/group，会话 id 通过 state + sessionStorage 传递
  const openChat = (item: ConversationItem) => {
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
        <div className="pane-title">消息</div>
        <div className="conversation-list">
          {conversations.length === 0 ? (
            <div className="empty-tip">暂无会话</div>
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
    </div>
  )
}
