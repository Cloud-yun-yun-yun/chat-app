import type { ReactElement } from 'react'
import { Navigate, Route, Routes } from 'react-router-dom'
import AppLayout from './layouts/AppLayout'
import LoginPage from './pages/login/LoginPage'
import MessagesLayout from './pages/messages/MessagesLayout'
import MessageDetail from './pages/messages/MessageDetail'
import FriendChatView from './pages/messages/FriendChatView'
import GroupChatView from './pages/messages/GroupChatView'
import GroupDetailPanel from './pages/messages/GroupDetailPanel'
import ContactsLayout from './pages/contacts/ContactsLayout'
import ContactDetail from './pages/contacts/ContactDetail'
import FriendRequestPanel from './pages/contacts/FriendRequestPanel'
import SettingsPage from './pages/settings/SettingsPage'
import { getToken } from './utils/request'

// 未登录跳登录页
function RequireAuth({ children }: { children: ReactElement }) {
  return getToken() ? children : <Navigate to="/login" replace />
}

// 路由表：所有页面都套在 AppLayout（最左侧导航）里
// 子路由通过父组件里的 <Outlet /> 渲染到对应位置
// 聊天路由不带数字 id，当前会话通过 history.state + sessionStorage 传递
export default function App() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />

      <Route element={<RequireAuth><AppLayout /></RequireAuth>}>
        <Route index element={<Navigate to="messages" replace />} />

        <Route path="messages" element={<MessagesLayout />}>
          <Route index element={<MessageDetail />} />
          <Route path="user" element={<FriendChatView />} />
          <Route path="group" element={<GroupChatView />} />
          <Route path="group/detail" element={<GroupDetailPanel />} />
        </Route>

        <Route path="contacts" element={<ContactsLayout />}>
          <Route index element={<ContactDetail />} />
          <Route path="requests" element={<FriendRequestPanel />} />
        </Route>

        <Route path="settings" element={<SettingsPage />} />
      </Route>
    </Routes>
  )
}
