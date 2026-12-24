import { useEffect, useState } from 'react'
import { FiDownload, FiExternalLink, FiFile, FiPlay } from 'react-icons/fi'
import Avatar from '@/components/Avatar'
import type { ChatViewMessage } from '@/types/chat'
import { resolveFileUrl } from '@/utils/file'
import { playAudio, subscribePlayState } from '@/utils/recorder'

interface MessageBubbleProps {
  msg: ChatViewMessage
  /** 群聊对方消息上方显示昵称 */
  showNickname?: boolean
  /** 我方最新消息的状态标签：'已读' / '已送达' */
  statusLabel?: string
  /** 群聊我方最新消息的已读人数标签：'N人已读' */
  readCountLabel?: string
}

function formatFileSize(size?: number | null): string {
  const n = Number(size) || 0
  if (n < 1024) return `${n}B`
  if (n < 1024 * 1024) return `${(n / 1024).toFixed(1)}KB`
  if (n < 1024 * 1024 * 1024) return `${(n / 1024 / 1024).toFixed(1)}MB`
  return `${(n / 1024 / 1024 / 1024).toFixed(1)}GB`
}

export default function MessageBubble({
  msg,
  showNickname = false,
  statusLabel = '',
  readCountLabel = '',
}: MessageBubbleProps) {
  const isAudio = msg.msgType === 'AUDIO' && !!msg.audio
  const isImage = msg.msgType === 'IMAGE' && !!msg.image
  const isFile = msg.msgType === 'FILE' && !!msg.file
  const imageUrl = resolveFileUrl(msg.image)
  const fileUrl = resolveFileUrl(msg.file)
  const [playing, setPlaying] = useState(false)
  const [previewUrl, setPreviewUrl] = useState('')

  useEffect(() => subscribePlayState((key) => {
    setPlaying(!!key && key === msg.audio)
  }), [msg.audio])

  const toggleAudio = () => {
    if (!msg.audio) return
    playAudio(msg.audio, msg.audio)
  }

  return (
    <div className={`msg-row ${msg.mine ? 'msg-row-right' : 'msg-row-left'}`}>
      <Avatar name={msg.nickname} avatar={msg.avatar} size={36} />

      <div className="msg-main">
        {!msg.mine && showNickname && <span className="msg-nickname">{msg.nickname}</span>}

        <div className={`msg-bubble ${msg.mine ? 'bubble-mine' : 'bubble-other'} ${isImage || isFile ? 'bubble-media' : ''}`}>
          {isAudio ? (
            <button type="button" className="audio-row" onClick={toggleAudio}>
              <FiPlay size={16} className={playing ? 'audio-playing' : ''} />
              <span>{msg.audioDuration || 1}&quot;</span>
            </button>
          ) : isImage ? (
            <button type="button" className="image-row" onClick={() => setPreviewUrl(imageUrl)}>
              <img src={imageUrl} alt={msg.content || '图片'} className="msg-image" />
            </button>
          ) : isFile ? (
            <div className="file-row">
              <FiFile size={26} className="file-icon" />
              <div className="file-main">
                <span className="file-name">{msg.fileName || '文件'}</span>
                <span className="file-meta">{formatFileSize(msg.fileSize)}</span>
              </div>
              <div className="file-ops">
                <button type="button" className="file-op" onClick={() => window.open(fileUrl, '_blank')}>
                  <FiExternalLink size={13} /> 预览
                </button>
                <a className="file-op" href={fileUrl} download={msg.fileName || 'download'}>
                  <FiDownload size={13} /> 下载
                </a>
              </div>
            </div>
          ) : (
            <span className="msg-content">{msg.content}</span>
          )}
        </div>

        <div className={`msg-meta ${msg.mine ? 'meta-right' : ''}`}>
          <span className="msg-time">{msg.time}</span>
          {statusLabel && <span className="msg-status">{statusLabel}</span>}
          {readCountLabel && <span className="msg-status">{readCountLabel}</span>}
        </div>
      </div>

      {previewUrl && (
        <div className="image-preview" onClick={() => setPreviewUrl('')}>
          <img src={previewUrl} alt="图片预览" />
        </div>
      )}
    </div>
  )
}
