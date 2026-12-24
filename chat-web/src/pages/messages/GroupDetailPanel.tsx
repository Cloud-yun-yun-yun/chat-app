import { useEffect, useState } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { getGroupDetail, quitGroup, updateGroupNickname } from '@/api'
import Avatar from '@/components/Avatar'
import Modal from '@/components/Modal'
import type { GroupDetailVO } from '@/types/api'
import type { ActiveChatTarget } from '@/types/chat'
import { clearActiveChat, readActiveChat } from '@/utils/activeChat'
import { loadAll } from '@/utils/messageStore'
import { showToast } from '@/utils/request'

export default function GroupDetailPanel() {
  const location = useLocation()
  const navigate = useNavigate()
  const state = location.state as ActiveChatTarget | null
  const saved = readActiveChat()
  const target = state?.type === 'GROUP' ? state : saved?.type === 'GROUP' ? saved : null

  const [detail, setDetail] = useState<GroupDetailVO | null>(null)
  const [loading, setLoading] = useState(true)
  const [nicknameOpen, setNicknameOpen] = useState(false)
  const [nicknameValue, setNicknameValue] = useState('')
  const [confirmQuit, setConfirmQuit] = useState(false)
  const [submitting, setSubmitting] = useState(false)

  const loadDetail = async () => {
    if (!target) return
    setLoading(true)
    try {
      setDetail(await getGroupDetail(target.id))
    } catch {
      // 错误提示已由 request 统一处理
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    void loadDetail()
  }, [target?.id])

  if (!target) {
    return <div className="chat-empty">请选择群聊</div>
  }

  const isOwner = !!detail && detail.myUserId === detail.groupOwner

  const openNicknameEdit = () => {
    setNicknameValue(detail?.myGroupNickname || '')
    setNicknameOpen(true)
  }

  const saveNickname = async () => {
    const value = nicknameValue.trim()
    if (!value) {
      showToast('群昵称不能为空')
      return
    }
    setSubmitting(true)
    try {
      await updateGroupNickname(target.id, value)
      showToast('群昵称已修改')
      setNicknameOpen(false)
      await loadDetail()
    } catch {
      // 错误提示已由 request 统一处理
    } finally {
      setSubmitting(false)
    }
  }

  const copyInviteCode = async () => {
    if (!detail?.inviteCode) return
    try {
      await navigator.clipboard.writeText(String(detail.inviteCode))
      showToast('邀请码已复制')
    } catch {
      showToast(`邀请码：${detail.inviteCode}`)
    }
  }

  const handleQuit = async () => {
    setSubmitting(true)
    try {
      await quitGroup(target.id)
      showToast(isOwner ? '群聊已解散' : '已退出群聊')
      setConfirmQuit(false)
      clearActiveChat()
      await loadAll()
      navigate('/messages', { replace: true })
    } catch {
      // 错误提示已由 request 统一处理
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div className="group-detail-panel">
      <div className="pane-title">群聊详情</div>

      {loading ? (
        <div className="empty-tip">加载中...</div>
      ) : !detail ? (
        <div className="empty-tip">群聊不存在或已解散</div>
      ) : (
        <div className="group-detail-body">
          <div className="detail-card">
            <div className="detail-row">
              <span className="detail-label">群名称</span>
              <span className="detail-value">{detail.groupName}</span>
            </div>
            <div className="detail-row">
              <span className="detail-label">我的昵称</span>
              <span className="detail-value">
                {detail.myGroupNickname || '未设置'}
                <button type="button" className="link-btn" onClick={openNicknameEdit}>修改</button>
              </span>
            </div>
            <div className="detail-row">
              <span className="detail-label">成员数量</span>
              <span className="detail-value">{detail.members.length} 人</span>
            </div>
            <div className="detail-row">
              <span className="detail-label">邀请码</span>
              <span className="detail-value">
                <strong className="invite-code">{detail.inviteCode}</strong>
                <button type="button" className="link-btn" onClick={() => void copyInviteCode()}>复制</button>
              </span>
            </div>
          </div>

          <div className="detail-card">
            <div className="detail-card-title">群成员（{detail.members.length}）</div>
            <div className="member-list">
              {detail.members.map((member) => (
                <div className="member-row" key={member.userId}>
                  <Avatar
                    name={member.groupNickname || member.nickname}
                    avatar={member.avatar}
                    size={38}
                  />
                  <span className="member-name">{member.groupNickname || member.nickname}</span>
                  {member.me && <span className="member-badge badge-me">我</span>}
                  {member.owner && <span className="member-badge badge-owner">群主</span>}
                </div>
              ))}
            </div>
          </div>
        </div>
      )}

      {/* 底部操作固定在最下方，不随成员列表滚动 */}
      {!loading && detail && (
        <div className="group-detail-footer">
          <button
            type="button"
            className={`btn-block group-exit-btn ${isOwner ? 'btn-danger' : 'btn-outline-danger'}`}
            onClick={() => setConfirmQuit(true)}
          >
            {isOwner ? '解散群聊' : '退出群聊'}
          </button>
        </div>
      )}

      {nicknameOpen && (
        <Modal
          title="修改群昵称"
          onClose={() => setNicknameOpen(false)}
          footer={
            <>
              <button type="button" className="btn-plain" onClick={() => setNicknameOpen(false)}>取消</button>
              <button type="button" className="btn-primary" disabled={submitting} onClick={() => void saveNickname()}>
                保存
              </button>
            </>
          }
        >
          <input
            className="form-input"
            autoFocus
            maxLength={50}
            placeholder="请输入群昵称"
            value={nicknameValue}
            onChange={(e) => setNicknameValue(e.target.value)}
            onKeyDown={(e) => e.key === 'Enter' && void saveNickname()}
          />
        </Modal>
      )}

      {confirmQuit && (
        <Modal
          title={isOwner ? '解散群聊' : '退出群聊'}
          onClose={() => setConfirmQuit(false)}
          footer={
            <>
              <button type="button" className="btn-plain" onClick={() => setConfirmQuit(false)}>取消</button>
              <button type="button" className="btn-danger" disabled={submitting} onClick={() => void handleQuit()}>
                确认
              </button>
            </>
          }
        >
          <p className="confirm-text">
            {isOwner
              ? '解散后聊天记录将全部清空，且不可恢复，确定解散吗？'
              : '确定要退出该群聊吗？'}
          </p>
        </Modal>
      )}
    </div>
  )
}
