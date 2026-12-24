import { useCallback, useEffect, useState } from 'react'
import {
  handleFriendRequest,
  listFriendRequests,
  markFriendRequestsRead,
} from '@/api'
import Avatar from '@/components/Avatar'
import type { FriendRequestVO } from '@/types/api'
import { formatTime } from '@/utils/conversation'
import { FRIEND_REQUEST_NOTICE_EVENT, loadFriendRequestUnread, loadAll } from '@/utils/messageStore'

const statusText = (status: number) => {
  if (status === 0) return '等待验证'
  if (status === 1) return '已同意'
  if (status === 2) return '已拒绝'
  return ''
}

export default function FriendRequestPanel() {
  const [requests, setRequests] = useState<FriendRequestVO[]>([])
  const [loading, setLoading] = useState(true)

  const load = useCallback(async (markRead = false) => {
    try {
      const list = (await listFriendRequests()) || []
      setRequests(list)
    } catch {
      // 错误提示已由 request 统一处理
    } finally {
      setLoading(false)
    }
    if (markRead) {
      try {
        await markFriendRequestsRead()
        await loadFriendRequestUnread()
      } catch {
        // 标记失败不影响列表展示
      }
    }
  }, [])

  useEffect(() => {
    void load(true)
    const onNotice = () => void load(true)
    window.addEventListener(FRIEND_REQUEST_NOTICE_EVENT, onNotice)
    return () => window.removeEventListener(FRIEND_REQUEST_NOTICE_EVENT, onNotice)
  }, [load])

  const handle = async (requestId: number, accept: boolean) => {
    try {
      await handleFriendRequest({ requestId, accept })
      await load(true)
      await loadAll()
    } catch {
      // 错误提示已由 request 统一处理
    }
  }

  return (
    <div className="request-panel">
      <div className="pane-title">好友申请</div>
      <div className="request-list">
        {loading ? (
          <div className="empty-tip">加载中...</div>
        ) : requests.length === 0 ? (
          <div className="empty-tip">暂无好友申请</div>
        ) : (
          requests.map((item) => {
            const isIn = item.direction === 'IN'
            const name = isIn ? item.fromName : item.toName
            const avatar = isIn ? item.fromAvatar : item.toAvatar
            const isNew = isIn && item.status === 0 && item.toUserRead === 0
            return (
              <div className="request-item" key={item.requestId}>
                <Avatar name={name} avatar={avatar} size={40} />
                <div className="request-main">
                  <div className="request-name-row">
                    <span className="request-name">{name}</span>
                    {isNew && <span className="request-new">新</span>}
                    <span className={`request-direction ${isIn ? 'tag-in' : 'tag-out'}`}>
                      {isIn ? '收到的申请' : '我发出的'}
                    </span>
                  </div>
                  <div className="request-msg">{item.message || (isIn ? '请求添加你为好友' : '向对方请求添加好友')}</div>
                  <div className="request-time">{formatTime(item.createTime)}</div>
                </div>
                <div className="request-actions">
                  {isIn && item.status === 0 ? (
                    <>
                      <button type="button" className="btn-plain btn-sm" onClick={() => void handle(item.requestId, false)}>
                        拒绝
                      </button>
                      <button type="button" className="btn-primary btn-sm" onClick={() => void handle(item.requestId, true)}>
                        同意
                      </button>
                    </>
                  ) : (
                    <span className={`request-status ${isIn ? '' : 'status-out'}`}>{statusText(item.status)}</span>
                  )}
                </div>
              </div>
            )
          })
        )}
      </div>
    </div>
  )
}
