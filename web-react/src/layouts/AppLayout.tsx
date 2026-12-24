import { useState } from 'react'
import { NavLink, Outlet, useNavigate } from 'react-router-dom'
import {
  FiLogOut,
  FiMaximize2,
  FiMessageSquare,
  FiMinimize2,
  FiSettings,
  FiUsers,
} from 'react-icons/fi'
import Tooltip from '@/components/Tooltip'
import { clearToken } from '@/utils/request'

// 最左侧导航：图标 + 悬停提示
const navItems = [
  { to: '/messages', label: '消息', icon: FiMessageSquare },
  { to: '/contacts', label: '联系人', icon: FiUsers },
  { to: '/settings', label: '设置', icon: FiSettings },
]

export default function AppLayout() {
  // 缩放模式：true = 小窗尺寸（默认），false = 全屏铺满
  const [compact, setCompact] = useState(true)
  const navigate = useNavigate()

  const handleLogout = () => {
    clearToken()
    navigate('/login', { replace: true })
  }

  return (
    <div className={`app-root${compact ? ' is-compact' : ''}`}>
      <div className="app-shell">
        <nav className="nav-rail">
          <div className="nav-top">
            {navItems.map(({ to, label, icon: Icon }) => (
              <Tooltip key={to} label={label}>
                <NavLink
                  to={to}
                  className={({ isActive }) => `nav-item${isActive ? ' is-active' : ''}`}
                >
                  <Icon size={18} />
                </NavLink>
              </Tooltip>
            ))}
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
              <button type="button" className="nav-action" onClick={handleLogout}>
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
    </div>
  )
}
