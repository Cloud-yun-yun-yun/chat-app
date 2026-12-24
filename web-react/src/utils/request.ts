import axios, { type AxiosRequestConfig, type AxiosResponse } from 'axios'

// 后端统一返回 { code: 1, msg, data }，code === 1 表示成功
export interface ApiResult<T = unknown> {
  code: number
  msg: string
  data: T
}

const TOKEN_KEY = 'token'

export const getToken = () => localStorage.getItem(TOKEN_KEY) || ''
export const setToken = (token: string) => localStorage.setItem(TOKEN_KEY, token)
export const clearToken = () => localStorage.removeItem(TOKEN_KEY)

// 浏览器端轻量提示（纯 DOM，不依赖任何跨端框架）
let toastTimer: number | undefined
export function showToast(message: string) {
  let el = document.getElementById('app-toast') as HTMLDivElement | null
  if (!el) {
    el = document.createElement('div')
    el.id = 'app-toast'
    el.style.cssText =
      'position:fixed;top:20px;left:50%;transform:translateX(-50%);padding:8px 16px;border-radius:6px;background:#1f2937;color:#fff;font-size:13px;z-index:9999;pointer-events:none;'
    document.body.appendChild(el)
  }
  el.textContent = message
  el.style.display = 'block'
  window.clearTimeout(toastTimer)
  toastTimer = window.setTimeout(() => {
    el!.style.display = 'none'
  }, 2500)
}

const http = axios.create({
  baseURL: '', // 走 vite.config.ts 的 /api、/files 代理
  timeout: 15000,
})

// 请求拦截：自动携带 token
http.interceptors.request.use((config) => {
  const token = getToken()
  if (token) config.headers.Authorization = `Bearer ${token}`
  return config
})

// 响应拦截：登录过期处理、解包 data、统一错误提示
http.interceptors.response.use(
  (response: AxiosResponse<ApiResult>) => {
    const body = response.data
    if (response.status === 401) {
      clearToken()
      showToast('登录已过期，请重新登录')
      return Promise.reject(body)
    }
    if (body && body.code === 1) {
      return body.data as never
    }
    showToast(body?.msg || '请求失败')
    return Promise.reject(body)
  },
  (error) => {
    if (error.response?.status === 401) {
      clearToken()
      showToast('登录已过期，请重新登录')
    } else {
      showToast('网络异常，请稍后重试')
    }
    return Promise.reject(error)
  },
)

// 统一请求入口：返回的是后端 body.data，而不是完整 { code, msg, data }
export function request<T = unknown>(config: AxiosRequestConfig): Promise<T> {
  return http.request(config) as unknown as Promise<T>
}
