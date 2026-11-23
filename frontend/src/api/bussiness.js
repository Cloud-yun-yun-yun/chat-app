import { request } from '../utils/request.js'

// ========== 用户模块 ==========

// 发送短信验证码：开发环境返回验证码
export const sendSmsCode = (phone) =>
  request({ url: '/api/user/sms/code', method: 'POST', data: { phone } })

// 短信验证码登录，返回 token
export const smsLogin = (phone, code) =>
  request({ url: '/api/user/sms/login', method: 'POST', data: { phone, code } })

// 退出登录
export const logout = (token) =>
  request({ url: '/api/user/logout', method: 'POST', data: { token } })

// 获取当前登录用户信息
export const getCurrentUser = () =>
  request({ url: '/api/msg' })

// 批量查询用户简要信息（昵称/头像），用于聊天页渲染消息气泡
export const getUserBriefs = (userIds) =>
  request({ url: '/api/user/briefs', method: 'POST', data: userIds })

// 更新当前用户信息：{ avatar, nickname, password } 至少一项
export const updateCurrentUser = (data) =>
  request({ url: '/api/msg/update', method: 'POST', data })

// ========== 群组模块 ==========

// 创建群聊，返回群信息
export const createGroup = (groupName) =>
  request({ url: '/api/group/create', method: 'POST', data: { groupName } })

// 通过邀请码加入群聊
export const joinGroup = (inviteCode) =>
  request({ url: '/api/group/join', method: 'POST', data: { inviteCode } })

// 退出群聊
export const quitGroup = (groupId) =>
  request({ url: `/api/group/quit/${groupId}`, method: 'POST' })

// 解散群聊
export const deleteGroup = (groupId) =>
  request({ url: `/api/group/delete/${groupId}`, method: 'POST' })

// 我的群列表
export const getMyGroups = () =>
  request({ url: '/api/group/my' })

// 群聊历史消息
export const getGroupMessages = (groupId) =>
  request({ url: `/api/group/${groupId}/messages` })