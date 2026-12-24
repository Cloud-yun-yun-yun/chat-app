import { Navigate, Route, Routes } from 'react-router-dom'
import AppLayout from './layouts/AppLayout'
import MessagesLayout from './pages/messages/MessagesLayout'
import MessageDetail from './pages/messages/MessageDetail'
import ContactsLayout from './pages/contacts/ContactsLayout'
import ContactDetail from './pages/contacts/ContactDetail'
import SettingsPage from './pages/settings/SettingsPage'

// 路由表：所有页面都套在 AppLayout（最左侧导航）里
// 子路由通过父组件里的 <Outlet /> 渲染到对应位置
export default function App() {
  return (
    <Routes>
      <Route element={<AppLayout />}>
        <Route index element={<Navigate to="messages" replace />} />

        <Route path="messages" element={<MessagesLayout />}>
          <Route index element={<MessageDetail />} />
          <Route path=":messageId" element={<MessageDetail />} />
        </Route>

        <Route path="contacts" element={<ContactsLayout />}>
          <Route index element={<ContactDetail />} />
          <Route path=":contactId" element={<ContactDetail />} />
        </Route>

        <Route path="settings" element={<SettingsPage />} />
      </Route>
    </Routes>
  )
}
