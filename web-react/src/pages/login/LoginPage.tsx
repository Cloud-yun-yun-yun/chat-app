import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { sendSmsCode, smsLogin } from '@/api'
import { getToken, setToken } from '@/utils/request'

const PHONE_PATTERN = /^1\d{10}$/

export default function LoginPage() {
  const navigate = useNavigate()
  const [phone, setPhone] = useState('18731701218')
  const [code, setCode] = useState('')
  const [counting, setCounting] = useState(0)
  const [sending, setSending] = useState(false)
  const [logging, setLogging] = useState(false)
  const timerRef = useRef<number | undefined>(undefined)

  // 已登录直接进消息页
  useEffect(() => {
    if (getToken()) navigate('/messages', { replace: true })
  }, [navigate])

  useEffect(() => () => window.clearInterval(timerRef.current), [])

  const startCountdown = () => {
    setCounting(60)
    window.clearInterval(timerRef.current)
    timerRef.current = window.setInterval(() => {
      setCounting((prev) => {
        if (prev <= 1) {
          window.clearInterval(timerRef.current)
          return 0
        }
        return prev - 1
      })
    }, 1000)
  }

  const handleSendCode = async () => {
    if (!PHONE_PATTERN.test(phone)) {
      window.alert('手机号格式不正确')
      return
    }
    if (sending || counting > 0) return
    setSending(true)
    try {
      const result = await sendSmsCode(phone)
      // 开发环境后端直接返回验证码，自动填入方便联调
      if (result) setCode(result)
      startCountdown()
    } catch {
      // 错误提示已由 request 统一处理
    } finally {
      setSending(false)
    }
  }

  const handleLogin = async (e: FormEvent) => {
    e.preventDefault()
    if (!phone || !code) {
      window.alert('请输入手机号和验证码')
      return
    }
    if (!PHONE_PATTERN.test(phone)) {
      window.alert('手机号格式不正确')
      return
    }
    if (logging) return
    setLogging(true)
    try {
      const token = await smsLogin(phone, code)
      setToken(token)
      navigate('/messages', { replace: true })
    } catch {
      // 错误提示已由 request 统一处理
    } finally {
      setLogging(false)
    }
  }

  return (
    <div className="login-page">
      <div className="login-card">
        <div className="login-brand">
          <img className="login-brand-icon" src="/favicon.svg" alt="云端通讯" />
          <span>云端通讯</span>
        </div>
        <p className="login-subtitle">请输入手机号完成登录或注册</p>

        <form onSubmit={handleLogin}>
          <label className="login-field">
            <span>手机号</span>
            <input
              type="tel"
              inputMode="numeric"
              maxLength={11}
              value={phone}
              onChange={(e) => setPhone(e.target.value)}
              placeholder="请输入手机号"
            />
          </label>

          <label className="login-field">
            <span>验证码</span>
            <div className="login-code-row">
              <input
                type="text"
                inputMode="numeric"
                maxLength={6}
                value={code}
                onChange={(e) => setCode(e.target.value)}
                placeholder="验证码"
              />
              <button
                type="button"
                className="login-code-btn"
                onClick={handleSendCode}
                disabled={sending || counting > 0}
              >
                {counting > 0 ? `${counting}s` : '获取验证码'}
              </button>
            </div>
          </label>

          <button type="submit" className="login-submit" disabled={logging}>
            {logging ? '登录中...' : '登录 / 注册'}
          </button>
        </form>
      </div>
    </div>
  )
}
