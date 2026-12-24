import { FiMessageSquare, FiSettings, FiUsers } from 'react-icons/fi'
import type { IconType } from 'react-icons'

export type EmptyDetailVariant = 'messages' | 'contacts' | 'settings'

const VARIANTS: Record<EmptyDetailVariant, { icon: IconType; text: string }> = {
  messages: { icon: FiMessageSquare, text: '请从会话列表选择会话' },
  contacts: { icon: FiUsers, text: '点击「新的朋友」查看好友申请' },
  settings: { icon: FiSettings, text: '在左侧修改个人资料' },
}

/**
 * 右侧详情栏的空占位符。
 * 三栏布局的第三栏始终存在；当没有选中会话 / 没有具体视图时，
 * 由这个组件渲染空状态，而不是让 <Outlet /> 什么都不渲染。
 */
export default function EmptyDetail({ variant }: { variant: EmptyDetailVariant }) {
  const { icon: Icon, text } = VARIANTS[variant]
  return (
    <div className="empty-detail">
      <span className="empty-detail-icon"><Icon size={32} /></span>
      <span className="empty-detail-text">{text}</span>
    </div>
  )
}
