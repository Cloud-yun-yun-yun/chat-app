import { useEffect, useState } from 'react'
import { NavLink, Outlet, useNavigate } from 'react-router-dom'
import {
  FiLogOut,
  FiMaximize2,
  FiMessageSquare,
  FiMinimize2,
  FiSettings,
  FiUsers,
} from 'react-icons/fi'
import { logout } from '@/api'
import Modal from '@/components/Modal'
import Tooltip from '@/components/Tooltip'
import { clearToken, getToken } from '@/utils/request'
import { initMessageStore, loadAll, loadFriendRequestUnread, useMessageStore } from '@/utils/messageStore'
import { connect, disconnect, resume } from '@/utils/ws'

// 最左侧导航：图标 + 悬停提示 + 未读红点
const navItems = [
  { to: '/messages', label: '消息', icon: FiMessageSquare },
  { to: '/contacts', label: '联系人', icon: FiUsers },
  { to: '/settings', label: '设置', icon: FiSettings },
]

function formatBadge(n: number): string {
  return n > 99 ? '99+' : String(n)
}

export default function AppLayout() {
  // 缩放模式：true = 小窗尺寸（默认），false = 全屏铺满
  const [compact, setCompact] = useState(true)
  // 退出登录二次确认弹窗
  const [confirmLogout, setConfirmLogout] = useState(false)
  const navigate = useNavigate()
  const { conversations, friendRequestUnread } = useMessageStore()
  const totalUnread = conversations.reduce((sum, item) => sum + (item.unread || 0), 0)

  // 全局建立唯一 WebSocket 连接 + 消息 store，并同步一次会话/好友申请未读
  useEffect(() => {
    initMessageStore()
    void loadAll()
    void loadFriendRequestUnread()
    connect()
    const onVisibility = () => {
      if (document.visibilityState === 'visible') resume()
    }
    document.addEventListener('visibilitychange', onVisibility)
    return () => {
      document.removeEventListener('visibilitychange', onVisibility)
      disconnect()
    }
  }, [])

  const handleLogout = () => {
    const token = getToken()
    if (token) void logout(token).catch(() => {})
    disconnect()
    clearToken()
    setConfirmLogout(false)
    navigate('/login', { replace: true })
  }

  return (
    <div className={`app-root${compact ? ' is-compact' : ''}`}>
      <div className="app-shell">
        <nav className="nav-rail">
          <div className="nav-top">
            {navItems.map(({ to, label, icon: Icon }) => {
              const badge = to === '/messages' ? totalUnread : to === '/contacts' ? friendRequestUnread : 0
              return (
                <Tooltip key={to} label={label}>
                  <NavLink
                    to={to}
                    className={({ isActive }) => `nav-item${isActive ? ' is-active' : ''}`}
                  >
                    <Icon size={18} />
                    {badge > 0 && <span className="nav-badge">{formatBadge(badge)}</span>}
                  </NavLink>
                </Tooltip>
              )
            })}
          </div>

          {/* 固定在导航最下方的两个操作：缩放/全屏、退出登录 */}
          <div className="nav-bottom">
            <Tooltip label={compact ? '全屏' : '缩放'}>
              <button
                type="button"
                className="nav-action"
                onClick={() => setCompact((value) => !value)}
              >
                {compact ? <FiMaximize2 size={18} /> : <FiMinimize2 size={18} />}
              </button>
            </Tooltip>
            <Tooltip label="退出登录">
              <button type="button" className="nav-action" onClick={() => setConfirmLogout(true)}>
                <FiLogOut size={18} />
              </button>
            </Tooltip>
          </div>
        </nav>

        {/* 子路由（消息/联系人/设置）挂载到这里 */}
        <div className="app-content">
          <Outlet />
        </div>
      </div>

      {confirmLogout && (
        <Modal
          title="退出登录"
          onClose={() => setConfirmLogout(false)}
          footer={
            <>
              <button type="button" className="btn-plain" onClick={() => setConfirmLogout(false)}>
                取消
              </button>
              <button type="button" className="btn-danger" onClick={handleLogout}>
                退出
              </button>
            </>
          }
        >
          <p className="confirm-text">退出后需要重新登录才能继续聊天，确定退出登录吗？</p>
        </Modal>
      )}
    </div>
  )
}
