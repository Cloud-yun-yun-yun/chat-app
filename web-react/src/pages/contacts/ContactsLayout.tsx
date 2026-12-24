import { NavLink, Outlet } from 'react-router-dom'

const contacts = [
  { id: '1', label: '联系人 1' },
  { id: '2', label: '联系人 2' },
]

// 联系人页：中间栏是联系人列表，右侧栏由子路由渲染
export default function ContactsLayout() {
  return (
    <div className="split-pane">
      <aside className="pane pane-list">
        <div className="pane-title">联系人</div>
        {contacts.map(({ id, label }) => (
          <NavLink
            key={id}
            to={`/contacts/${id}`}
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
