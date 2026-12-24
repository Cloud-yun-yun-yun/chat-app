import { useEffect, useRef, useState, type ChangeEvent, type KeyboardEvent, type ReactNode } from 'react'
import { FiFile, FiImage, FiMic, FiPlus, FiSend, FiSquare, FiVolume2 } from 'react-icons/fi'
import MessageBubble from '@/components/MessageBubble'
import { useAudioRecorder } from '@/hooks/useAudioRecorder'
import type { ChatViewMessage, RecordedAudio } from '@/types/chat'
import { showToast } from '@/utils/request'
import { stopPlayback } from '@/utils/recorder'

interface ChatViewProps {
  title: string
  messages: ChatViewMessage[]
  showNickname?: boolean
  /** 我方最新消息的状态标签（如 已读 / 已送达） */
  statusLabel?: string
  /** 群聊我方最新消息的已读人数标签（如 2人已读） */
  readCountLabel?: string
  /** 右上角操作按钮（好友：三点菜单；群聊：进入群详情） */
  headerAction?: ReactNode
  onSend: (content: string) => void | Promise<void>
  onSendAudio: (audio: RecordedAudio) => void | Promise<void>
  onSendImage: (file: File) => void | Promise<void>
  onSendFile: (file: File) => void | Promise<void>
}

export default function ChatView({
  title,
  messages,
  showNickname = false,
  statusLabel = '',
  readCountLabel = '',
  headerAction,
  onSend,
  onSendAudio,
  onSendImage,
  onSendFile,
}: ChatViewProps) {
  const [inputValue, setInputValue] = useState('')
  const [attachmentOpen, setAttachmentOpen] = useState(false)
  const bodyRef = useRef<HTMLDivElement>(null)
  const imageInputRef = useRef<HTMLInputElement>(null)
  const fileInputRef = useRef<HTMLInputElement>(null)

  // 录音：原生 getUserMedia + MediaRecorder，与 H5 端一致
  const { recording: recordingMode, start, stop } = useAudioRecorder(onSendAudio)

  // 消息变化自动滚到底部
  useEffect(() => {
    const el = bodyRef.current
    if (el) el.scrollTop = el.scrollHeight
  }, [messages])

  // 卸载时停止音频播放
  useEffect(() => () => stopPlayback(), [])

  const handleSend = () => {
    const content = inputValue.trim()
    if (!content) {
      showToast('消息不能为空')
      return
    }
    setInputValue('')
    void onSend(content)
  }

  const handleKeyDown = (e: KeyboardEvent<HTMLTextAreaElement>) => {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault()
      handleSend()
    }
  }

  const handleImageChange = (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0]
    e.target.value = ''
    setAttachmentOpen(false)
    if (file) void onSendImage(file)
  }

  const handleFileChange = (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0]
    e.target.value = ''
    setAttachmentOpen(false)
    if (file) void onSendFile(file)
  }

  // 取最新一条我方消息 id，只在它下方展示已读状态
  const latestMineId = [...messages].reverse().find((m) => m.mine)?.id

  return (
    <div className="chat-view">
      <div className="chat-view-header">
        <span className="chat-view-title">{title}</span>
        {headerAction && <div className="chat-view-action">{headerAction}</div>}
      </div>

      <div className="chat-view-body" ref={bodyRef}>
        {messages.length === 0 ? (
          <div className="chat-empty">暂无消息，来打个招呼吧~</div>
        ) : (
          messages.map((msg) => (
            <MessageBubble
              key={msg.id}
              msg={msg}
              showNickname={showNickname}
              statusLabel={msg.id === latestMineId ? statusLabel : ''}
              readCountLabel={msg.id === latestMineId ? readCountLabel : ''}
            />
          ))
        )}
      </div>

      {/* 底部输入框：高度约占整体页面 1/4 */}
      <div className="chat-input-area">
        <div className="chat-input-box">
          {recordingMode ? (
            <div className="record-placeholder">
              <FiVolume2 size={18} /> 正在录音，点击左侧麦克风结束并发送
            </div>
          ) : (
            <textarea
              className="chat-textarea"
              placeholder="请输入信息"
              maxLength={500}
              value={inputValue}
              onChange={(e) => setInputValue(e.target.value)}
              onKeyDown={handleKeyDown}
            />
          )}

          <div className="chat-toolbar">
            <div className="chat-toolbar-left">
              <button
                type="button"
                className={`chat-tool-btn ${recordingMode ? 'is-recording' : ''}`}
                title={recordingMode ? '结束录音并发送' : '开始录音'}
                onClick={() => (recordingMode ? stop() : void start())}
              >
                {recordingMode ? <FiSquare size={17} /> : <FiMic size={18} />}
              </button>

              <div className="attachment-wrap">
                <button
                  type="button"
                  className="chat-tool-btn"
                  title="更多"
                  onClick={() => setAttachmentOpen((v) => !v)}
                >
                  <FiPlus size={20} />
                </button>

                {attachmentOpen && (
                  <div className="attachment-popover">
                    <button
                      type="button"
                      className="attachment-item"
                      onClick={() => imageInputRef.current?.click()}
                    >
                      <FiImage size={16} /> 上传图片
                    </button>
                    <button
                      type="button"
                      className="attachment-item"
                      onClick={() => fileInputRef.current?.click()}
                    >
                      <FiFile size={16} /> 上传文件
                    </button>
                  </div>
                )}
              </div>
            </div>

            <button type="button" className="chat-send-btn" onClick={handleSend} disabled={recordingMode}>
              <FiSend size={15} /> 发送
            </button>
          </div>
        </div>
      </div>

      <input ref={imageInputRef} type="file" accept="image/*" hidden onChange={handleImageChange} />
      <input ref={fileInputRef} type="file" hidden onChange={handleFileChange} />
    </div>
  )
}
