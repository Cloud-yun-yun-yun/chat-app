import { useEffect, useRef, useState } from 'react'
import { FiChevronRight } from 'react-icons/fi'
import { getCurrentUser, updateCurrentUser, uploadAvatar } from '@/api'
import Avatar from '@/components/Avatar'
import EmptyDetail from '@/components/EmptyDetail'
import Modal from '@/components/Modal'
import type { User } from '@/types/api'
import { loadAll } from '@/utils/messageStore'
import { showToast } from '@/utils/request'

type EditType = 'nickname' | 'phone' | null

// 设置页最简版：只展示头像/昵称/手机号，右侧不渲染视图
export default function SettingsPage() {
  const [user, setUser] = useState<User | null>(null)
  const [editType, setEditType] = useState<EditType>(null)
  const [editValue, setEditValue] = useState('')
  const [saving, setSaving] = useState(false)
  const fileInputRef = useRef<HTMLInputElement>(null)

  const loadUser = async () => {
    try {
      setUser(await getCurrentUser())
    } catch {
      // 错误提示已由 request 统一处理
    }
  }

  useEffect(() => {
    void loadUser()
  }, [])

  const chooseAvatar = async (file?: File) => {
    if (!file) return
    try {
      await uploadAvatar(file)
      await loadUser()
      await loadAll()
      showToast('头像已更新')
    } catch {
      // 错误提示已由 request 统一处理
    }
  }

  const openEdit = (type: Exclude<EditType, null>) => {
    setEditType(type)
    // 后端返回的手机号是脱敏号，修改时必须重新输入完整号码
    setEditValue(type === 'nickname' ? user?.nickname || '' : '')
  }

  const saveEdit = async () => {
    const value = editValue.trim()
    if (editType === 'nickname' && !value) {
      showToast('昵称不能为空')
      return
    }
    if (editType === 'phone' && !/^1\d{10}$/.test(value)) {
      showToast('手机号格式不正确')
      return
    }
    setSaving(true)
    try {
      await updateCurrentUser(editType === 'nickname' ? { nickname: value } : { phone: value })
      setEditType(null)
      await loadUser()
      await loadAll()
      showToast('保存成功')
    } catch {
      // 错误提示已由 request 统一处理
    } finally {
      setSaving(false)
    }
  }

  return (
    <div className="split-pane">
      <aside className="pane pane-list">
        <div className="pane-title">设置</div>
        <div className="setting-list">
          <button type="button" className="setting-row" onClick={() => fileInputRef.current?.click()}>
            <span>头像</span>
            <span className="setting-value">
              <Avatar name={user?.nickname} avatar={user?.avatar} size={44} />
              <FiChevronRight size={16} />
            </span>
          </button>

          <button type="button" className="setting-row" onClick={() => openEdit('nickname')}>
            <span>昵称</span>
            <span className="setting-value">
              <span className="setting-text">{user?.nickname || '未设置'}</span>
              <FiChevronRight size={16} />
            </span>
          </button>

          <button type="button" className="setting-row" onClick={() => openEdit('phone')}>
            <span>手机号</span>
            <span className="setting-value">
              <span className="setting-text">{user?.phone || '未设置'}</span>
              <FiChevronRight size={16} />
            </span>
          </button>
        </div>

        <input
          ref={fileInputRef}
          type="file"
          accept="image/*"
          hidden
          onChange={(e) => {
            const file = e.target.files?.[0]
            e.target.value = ''
            void chooseAvatar(file)
          }}
        />
      </aside>

      {/* 设置页没有具体详情视图，右侧渲染空占位符 */}
      <section className="pane pane-detail">
        <EmptyDetail variant="settings" />
      </section>

      {editType && (
        <Modal
          title={editType === 'nickname' ? '修改昵称' : '修改手机号'}
          onClose={() => setEditType(null)}
          footer={
            <>
              <button type="button" className="btn-plain" onClick={() => setEditType(null)}>取消</button>
              <button type="button" className="btn-primary" disabled={saving} onClick={() => void saveEdit()}>
                {saving ? '保存中...' : '保存'}
              </button>
            </>
          }
        >
          <input
            className="form-input"
            autoFocus
            maxLength={editType === 'phone' ? 11 : 20}
            placeholder={editType === 'nickname' ? '请输入昵称' : '请输入完整手机号'}
            value={editValue}
            onChange={(e) => setEditValue(e.target.value)}
            onKeyDown={(e) => e.key === 'Enter' && void saveEdit()}
          />
        </Modal>
      )}
    </div>
  )
}
