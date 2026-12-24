import EmptyDetail from '@/components/EmptyDetail'

// /contacts 的 index 路由：联系人没有具体详情视图，右侧渲染空占位符
// 仅「新的朋友」(/contacts/requests) 会替换为好友申请列表
export default function ContactDetail() {
  return <EmptyDetail variant="contacts" />
}
