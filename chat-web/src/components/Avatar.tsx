import { useEffect, useState } from 'react'
import { resolveFileUrl } from '@/utils/file'

interface AvatarProps {
  name?: string
  avatar?: string | null
  size?: number
  /** 群聊使用淡紫底，私聊使用淡蓝底 */
  isGroup?: boolean
}

/** 圆形头像：有图片显示图片，无图片或加载失败时显示名称首字 */
export default function Avatar({ name = '', avatar, size = 44, isGroup = false }: AvatarProps) {
  const src = resolveFileUrl(avatar)
  const [failed, setFailed] = useState(false)
  useEffect(() => setFailed(false), [src])
  const letter = name.trim() ? name.trim()[0] : '?'

  return (
    <div
      className={`avatar${isGroup ? ' avatar-group' : ''}`}
      style={{ width: size, height: size, fontSize: Math.round(size * 0.4) }}
    >
      {src && !failed ? (
        <img
          src={src}
          alt={name}
          className="avatar-img"
          onError={() => setFailed(true)}
        />
      ) : (
        <span className="avatar-letter">{letter}</span>
      )}
    </div>
  )
}
