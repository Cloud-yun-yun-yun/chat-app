import { useState } from 'react'
import { searchFriend, sendFriendRequest } from '@/api'
import Avatar from '@/components/Avatar'
import Modal from '@/components/Modal'
import type { FriendSearchVO } from '@/types/api'
import { showToast } from '@/utils/request'

interface AddFriendModalProps {
  onClose: () => void
  onSuccess?: () => void
}

export default function AddFriendModal({ onClose, onSuccess }: AddFriendModalProps) {
  const [phone, setPhone] = useState('')
  const [searching, setSearching] = useState(false)
  const [result, setResult] = useState<FriendSearchVO | null>(null)
  const [message, setMessage] = useState('')

  const doSearch = async () => {
    const value = phone.trim()
    if (!/^1\d{10}$/.test(value)) {
      showToast('手机号格式不正确')
      return
    }
    setSearching(true)
    try {
      setResult(await searchFriend(value))
    } catch {
      setResult(null)
    } finally {
      setSearching(false)
    }
  }

  const doSend = async () => {
    if (!result || result.isSelf || result.isFriend || result.requestSent) return
    try {
      await sendFriendRequest({ phone: phone.trim(), message: message.trim() })
      showToast('好友申请已发送')
      onSuccess?.()
      onClose()
    } catch {
      // 错误提示已由 request 统一处理
    }
  }

  return (
    <Modal
      title="添加朋友"
      onClose={onClose}
      footer={<button type="button" className="btn-plain" onClick={onClose}>关闭</button>}
    >
      <div className="form-row">
        <input
          className="form-input"
          type="number"
          maxLength={11}
          placeholder="请输入对方手机号"
          value={phone}
          onChange={(e) => setPhone(e.target.value)}
          onKeyDown={(e) => e.key === 'Enter' && void doSearch()}
        />
        <button type="button" className="btn-primary btn-sm" disabled={searching} onClick={() => void doSearch()}>
          {searching ? '搜索中' : '搜索'}
        </button>
      </div>

      {result && (
        <div className="search-result-box">
          <Avatar name={result.nickname} avatar={result.avatar} size={44} />
          <div className="search-result-main">
            <div className="search-result-name">{result.nickname}</div>
            <div className="search-result-status">
              {result.isSelf && '这是你自己'}
              {result.isFriend && '你们已经是好友'}
              {result.requestSent && '已发送过申请，等待对方处理'}
              {!result.isSelf && !result.isFriend && !result.requestSent && (
                <input
                  className="form-input"
                  maxLength={100}
                  placeholder="验证消息（可选）"
                  value={message}
                  onChange={(e) => setMessage(e.target.value)}
                />
              )}
            </div>
          </div>
        </div>
      )}

      {result && !result.isSelf && !result.isFriend && !result.requestSent && (
        <button type="button" className="btn-primary btn-block" onClick={() => void doSend()}>
          发送申请
        </button>
      )}
    </Modal>
  )
}
