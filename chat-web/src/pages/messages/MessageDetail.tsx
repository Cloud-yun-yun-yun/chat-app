import EmptyDetail from '@/components/EmptyDetail'

// /messages 的 index 路由：右侧详情栏渲染空占位符
// 点击中间会话列表后，由 /messages/user 或 /messages/group 替换为聊天视图
export default function MessageDetail() {
  return <EmptyDetail variant="messages" />
}
