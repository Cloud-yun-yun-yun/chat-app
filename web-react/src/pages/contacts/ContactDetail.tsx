import { useParams } from 'react-router-dom'

export default function ContactDetail() {
  const { contactId } = useParams()
  return <div className="pane-title">联系人{contactId ? ` ${contactId}` : ''}</div>
}
