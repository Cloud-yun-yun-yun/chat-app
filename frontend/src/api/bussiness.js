import { request } from '../utils/request.js'
import { apiUrl } from '../utils/env.js'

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

// 更新当前用户信息：{ avatar, nickname, phone } 至少一项
export const updateCurrentUser = (data) =>
  request({ url: '/api/msg/update', method: 'POST', data })

// 上传头像：选择本地文件后调用，返回新的头像地址
export const uploadAvatar = (filePath) =>
  new Promise((resolve, reject) => {
    uni.uploadFile({
      url: apiUrl('/api/msg/avatar'),
      filePath,
      name: 'file',
      header: {
        Authorization: uni.getStorageSync('token')
          ? 'Bearer ' + uni.getStorageSync('token')
          : '',
      },
      success: (res) => {
        const body = JSON.parse(res.data)
        if (body && body.code === 1) {
          resolve(body.data)
        } else {
          uni.showToast({ title: (body && body.msg) || '上传失败', icon: 'none' })
          reject(body)
        }
      },
      fail: () => {
        uni.showToast({ title: '网络异常，请稍后重试', icon: 'none' })
        reject(new Error('upload fail'))
      },
    })
  })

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

// 发送群聊消息：HTTP 入队，由 MQ 消费者推送给除发送者外的群成员。
// 图片/文件消息各自携带对应字段：IMAGE 传 image；FILE 传 file + fileName + fileSize
export const sendGroupMessage = (groupId, content, msgType, audio, audioDuration, image, fileName, file, fileSize) =>
  request({ url: '/api/group/send', method: 'POST', data: { groupId, content, msgType, audio, audioDuration, image, fileName, file, fileSize } })

// 标记群消息已读：lastMessageId 为已读游标，进入群聊页 / 收到新消息时调用
export const markGroupMessagesRead = (groupId, lastMessageId) =>
  request({
    url: `/api/group/${groupId}/read${lastMessageId == null ? '' : `?lastMessageId=${lastMessageId}`}`,
    method: 'POST',
  })

// 查询群消息已读人数（权威）：返回 { messageId, readCount }，按 messageId 直接覆盖对应消息的已读人数
export const getGroupReadCount = (groupId, lastMessageId) =>
  request({
    url: `/api/group/${groupId}/read-count${lastMessageId == null ? '' : `?lastMessageId=${lastMessageId}`}`,
  })

// 群聊详情（成员列表 / 邀请码 / 我的昵称）
export const getGroupDetail = (groupId) =>
  request({ url: `/api/group/${groupId}/detail` })

// 修改我的群昵称：{ groupId, groupNickname }
export const updateGroupNickname = (groupId, groupNickname) =>
  request({ url: '/api/group/member/nickname', method: 'POST', data: { groupId, groupNickname } })

// ========== 好友模块 ==========

// 我的好友列表
export const listFriends = () =>
  request({ url: '/api/friend/list' })

// 按手机号搜索用户，判断是否好友/是否已申请
export const searchFriend = (phone) =>
  request({ url: `/api/friend/search?phone=${phone}` })

// 发送好友申请：{ phone, message }
export const sendFriendRequest = (data) =>
  request({ url: '/api/friend/request', method: 'POST', data })

// 我收到的好友申请列表
export const listFriendRequests = () =>
  request({ url: '/api/friend/request/list' })

// 接收方标记收到的申请为已读：进入申请列表页时调用
export const markFriendRequestsRead = () =>
  request({ url: '/api/friend/request/read', method: 'PUT' })

// 处理好友申请：{ requestId, accept }
export const handleFriendRequest = (data) =>
  request({ url: '/api/friend/request/handle', method: 'POST', data })

// 删除好友
export const removeFriend = (friendId) =>
  request({ url: `/api/friend/${friendId}`, method: 'DELETE' })

// 私聊历史消息
export const getPrivateMessages = (friendId) =>
  request({ url: `/api/friend/${friendId}/messages` })

// 标记与好友的私聊已读：lastId 为已读游标，服务端把 id <= lastId 的好友消息置为已读
export const markPrivateMessagesRead = (friendId, lastId) =>
  request({
    url: `/api/friend/${friendId}/read${lastId == null ? '' : `?lastId=${lastId}`}`,
    method: 'PUT',
  })

// 发送私聊消息：HTTP 入队，由 MQ 消费者推送给收发双方。
// 图片/文件消息各自携带对应字段：IMAGE 传 image；FILE 传 file + fileName + fileSize
export const sendPrivateMessage = (toUserId, content, msgType, audio, audioDuration, image, fileName, file, fileSize) =>
  request({ url: '/api/friend/send', method: 'POST', data: { toUserId, content, msgType, audio, audioDuration, image, fileName, file, fileSize } })

// ========== 对象存储模块 ==========

// 上传文件到对象存储：dir 指定存放目录（audio 为语音），返回 { key, url }
export const uploadToObjectStorage = (filePath, dir) => {
  // H5 录音场景传入 File/Blob 对象：uni.uploadFile 只收字符串路径，
  // 对象类型走原生 XMLHttpRequest 上传，避免类型校验报错
  if (typeof Blob !== 'undefined' && filePath instanceof Blob) {
    return uploadBlob(filePath, dir)
  }
  return uploadByUni(filePath, dir)
}

// 浏览器 Blob/File 上传：拼 FormData 走 /api/upload，与 uni.uploadFile 字段完全一致
function uploadBlob(file, dir) {
  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest()
    xhr.open('POST', apiUrl('/api/upload'))
    const token = uni.getStorageSync('token')
    if (token) xhr.setRequestHeader('Authorization', 'Bearer ' + token)
    xhr.onreadystatechange = () => {
      if (xhr.readyState !== 4) return
      try {
        const body = JSON.parse(xhr.responseText)
        if (xhr.status >= 200 && xhr.status < 300 && body && body.code === 1 && body.data && body.data.key) {
          resolve(body.data)
        } else {
          uni.showToast({ title: (body && body.msg) || '上传失败', icon: 'none' })
          reject(body || new Error('upload fail'))
        }
      } catch (e) {
        uni.showToast({ title: '网络异常，请稍后重试', icon: 'none' })
        reject(e)
      }
    }
    xhr.onerror = () => {
      uni.showToast({ title: '网络异常，请稍后重试', icon: 'none' })
      reject(new Error('upload fail'))
    }
    const form = new FormData()
    form.append('dir', dir)
    // 带文件名上传，供服务端按 Content-Type/魔数识别格式
    form.append('file', file, file.name || 'voice.webm')
    xhr.send(form)
  })
}

// 字符串临时路径（图片/头像等）：走 uni.uploadFile
function uploadByUni(filePath, dir) {
  return new Promise((resolve, reject) => {
    uni.uploadFile({
      url: apiUrl('/api/upload'),
      filePath,
      name: 'file',
      formData: { dir },
      header: {
        Authorization: uni.getStorageSync('token')
          ? 'Bearer ' + uni.getStorageSync('token')
          : '',
      },
      success: (res) => {
        const body = JSON.parse(res.data)
        if (body && body.code === 1 && body.data && body.data.key) {
          resolve(body.data)
        } else {
          uni.showToast({ title: (body && body.msg) || '上传失败', icon: 'none' })
          reject(body)
        }
      },
      fail: () => {
        uni.showToast({ title: '网络异常，请稍后重试', icon: 'none' })
        reject(new Error('upload fail'))
      },
    })
  })
}

// 上传语音文件：固定落到 audio 目录，返回 { key, url }
export const uploadAudio = (filePath) => uploadToObjectStorage(filePath, 'audio')

// 上传图片：固定落到 image 目录，返回 { key, url }
export const uploadImage = (filePath) => uploadToObjectStorage(filePath, 'image')

// 上传普通文件：固定落到 file 目录，返回 { key, url }
export const uploadFileAttachment = (filePath) => uploadToObjectStorage(filePath, 'file')