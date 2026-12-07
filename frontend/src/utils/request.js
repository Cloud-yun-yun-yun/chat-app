// 统一请求封装：携带 token、统一错误提示、自动处理登录过期
import { apiUrl } from './env.js'

export function request(options) {
  return new Promise((resolve, reject) => {
    uni.request({
      url: apiUrl(options.url),
      method: options.method || 'GET',
      data: options.data || {},
      header: {
        ...(options.header || {}),
        Authorization: uni.getStorageSync('token')
          ? 'Bearer ' + uni.getStorageSync('token')
          : '',
      },
      success: (res) => {
        if (res.statusCode === 401) {
          uni.removeStorageSync('token')
          uni.showToast({ title: '登录已过期，请重新登录', icon: 'none' })
          reject(res.data)
          return
        }
        const body = res.data
        if (body && body.code === 1) {
          resolve(body.data)
        } else {
          uni.showToast({ title: (body && body.msg) || '请求失败', icon: 'none' })
          reject(body)
        }
      },
      fail: () => {
        uni.showToast({ title: '网络异常，请稍后重试', icon: 'none' })
        reject(new Error('network error'))
      },
    })
  })
}