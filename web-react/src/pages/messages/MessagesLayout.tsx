import { NavLink, Outlet } from 'react-router-dom'

// 占位会话：点击后把 id 带到 /messages/:messageId
const conversations = [
  { id: '1', label: '会话 1' },
  { id: '2', label: '会话 2' },
]

// 消息页：中间栏是会话列表，右侧栏由子路由渲染
export default function MessagesLayout() {
  return (
    <div className="split-pane">
      <aside className="pane pane-list">
        <div className="pane-title">消息</div>
        {conversations.map(({ id, label }) => (
          <NavLink
            key={id}
            to={`/messages/${id}`}
            className={({ isActive }) => `list-item${isActive ? ' is-active' : ''}`}
          >
            {label}
          </NavLink>
        ))}
      </aside>

      <section className="pane pane-detail">
        <Outlet />
      </section>
    </div>
  )
}
