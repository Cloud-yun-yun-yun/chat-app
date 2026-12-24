import { useParams } from 'react-router-dom'

// 右侧详情：通过 useParams 读取中间栏传过来的消息 id
export default function MessageDetail() {
  const { messageId } = useParams()
  return <div className="pane-title">消息{messageId ? ` ${messageId}` : ''}</div>
}
