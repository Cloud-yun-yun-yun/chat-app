import { request } from '@/utils/request'
import type { UpdateUserPayload, User, UserBriefVO } from '@/types/api'

// ========== 用户模块 ==========

// 发送短信验证码：开发环境返回验证码
export const sendSmsCode = (phone: string) =>
  request<string>({ url: '/api/user/sms/code', method: 'POST', data: { phone } })

// 短信验证码登录，返回 token
export const smsLogin = (phone: string, code: string) =>
  request<string>({ url: '/api/user/sms/login', method: 'POST', data: { phone, code } })

// 退出登录
export const logout = (token: string) =>
  request<void>({ url: '/api/user/logout', method: 'POST', data: { token } })

// 获取当前登录用户信息（后端路径为 /api/msg）
export const getCurrentUser = () => request<User>({ url: '/api/msg' })

// 批量查询用户简要信息（昵称/头像），用于聊天页渲染消息气泡
export const getUserBriefs = (userIds: number[]) =>
  request<Record<string, UserBriefVO>>({ url: '/api/user/briefs', method: 'POST', data: userIds })

// 更新当前用户信息：{ avatar, nickname, phone } 至少一项
export const updateCurrentUser = (data: UpdateUserPayload) =>
  request<void>({ url: '/api/msg/update', method: 'POST', data })

// 上传头像：选择本地文件后调用，返回新的头像地址
export const uploadAvatar = (file: File) => {
  const form = new FormData()
  form.append('file', file, file.name)
  return request<string>({ url: '/api/msg/avatar', method: 'POST', data: form })
}
