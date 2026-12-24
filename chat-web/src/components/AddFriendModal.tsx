import { useEffect, useState } from 'react'
import { FiSearch, FiX } from 'react-icons/fi'
import { searchFriend, sendFriendRequest } from '@/api'
import Avatar from '@/components/Avatar'
import type { FriendSearchVO } from '@/types/api'
import { showToast } from '@/utils/request'

interface AddFriendModalProps {
  onClose: () => void
  onSuccess?: () => void
}

// 添加好友弹窗：自带遮罩与面板结构，不复用通用 Modal
export default function AddFriendModal({ onClose, onSuccess }: AddFriendModalProps) {
  const [phone, setPhone] = useState('')
  const [searching, setSearching] = useState(false)
  const [result, setResult] = useState<FriendSearchVO | null>(null)
  const [searched, setSearched] = useState(false)
  const [message, setMessage] = useState('')

  // ESC 关闭
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose()
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [onClose])

  const doSearch = async () => {
    const value = phone.trim()
    if (!/^1\d{10}$/.test(value)) {
      showToast('手机号格式不正确')
      return
    }
    setSearching(true)
    setMessage('')
    try {
      setResult(await searchFriend(value))
    } catch {
      setResult(null)
    } finally {
      setSearching(false)
      setSearched(true)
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

  const canRequest = !!result && !result.isSelf && !result.isFriend && !result.requestSent

  // 结果卡片右侧的状态文案
  const statusText = result
    ? result.isSelf
      ? '这是你自己'
      : result.isFriend
        ? '你们已经是好友'
        : result.requestSent
          ? '已发送过申请，等待对方处理'
          : '可以添加为好友'
    : ''

  return (
    <div className="afm-mask" onClick={onClose}>
      <div
        className="afm-panel"
        role="dialog"
        aria-modal="true"
        aria-label="添加好友"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="afm-header">
          <span className="afm-title">添加好友</span>
          <button type="button" className="afm-close" aria-label="关闭" title="关闭" onClick={onClose}>
            <FiX size={18} />
          </button>
        </div>

        <div className="afm-body">
          <div className="afm-search">
            <input
              className="afm-input"
              type="tel"
              inputMode="numeric"
              maxLength={11}
              placeholder="请输入对方手机号"
              value={phone}
              onChange={(e) => setPhone(e.target.value)}
              onKeyDown={(e) => e.key === 'Enter' && void doSearch()}
            />
            <button
              type="button"
              className="btn-primary afm-search-btn"
              disabled={searching}
              onClick={() => void doSearch()}
            >
              {searching ? '搜索中' : '搜索'}
            </button>
          </div>

          {result && (
            <div className="afm-card">
              <Avatar name={result.nickname} avatar={result.avatar} size={48} />
              <div className="afm-card-info">
                <div className="afm-card-name">{result.nickname}</div>
                <div className="afm-card-desc">
                  {result.isSelf || result.isFriend || result.requestSent ? statusText : `${phone.trim()}`}
                </div>
              </div>
              <span className={`afm-tag${canRequest ? '' : ' afm-tag-muted'}`}>{statusText}</span>
            </div>
          )}

          {canRequest && (
            <>
              <input
                className="afm-input afm-msg-input"
                maxLength={100}
                placeholder="验证消息（可选）"
                value={message}
                onChange={(e) => setMessage(e.target.value)}
                onKeyDown={(e) => e.key === 'Enter' && void doSend()}
              />
              <button type="button" className="btn-primary afm-send" onClick={() => void doSend()}>
                发送申请
              </button>
            </>
          )}

          {!result && searched && !searching && (
            <div className="afm-hint">
              <FiSearch size={15} />
              <span>没有找到该手机号对应的用户</span>
            </div>
          )}
        </div>
      </div>
    </div>
  )
}