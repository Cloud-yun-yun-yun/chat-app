<script setup>
import { ref } from 'vue'
import { onLoad, onUnload } from '@dcloudio/uni-app'
import { sendSmsCode, smsLogin, getCurrentUser } from '../../api/bussiness.js'
import { connect } from '../../utils/ws.js'

const phone = ref('')
const code = ref('')
const counting = ref(0)
const isLogging = ref(false)
const isSending = ref(false)
let timer = null

// 初次进入：已登录则进入聊天页，未登录则停留在登录页
const redirectIfLoggedIn = async () => {
  const token = uni.getStorageSync('token')
  if (!token) return
  try {
    await getCurrentUser()
    uni.switchTab({ url: '/pages/message/message' })
  } catch (e) {
    // token 无效：request 已完成本地 token 清理，停留在登录页
  }
}

const sendCode = async () => {
  if (!/^1\d{10}$/.test(phone.value)) {
    uni.showToast({ title: '手机号格式不正确', icon: 'none' })
    return
  }
  if (isSending.value) return
  isSending.value = true
  try {
    const result = await sendSmsCode(phone.value)
    // 开发环境后端直接返回验证码，自动填入输入框，方便联调
    if (result) {
      code.value = result
    }
    uni.showToast({ title: result ? '验证码已自动填入' : '验证码已发送', icon: 'none' })
    startCountdown()
  } catch (e) {
    // 错误提示已由 request 统一处理
  } finally {
    isSending.value = false
  }
}

const login = async () => {
  if (!phone.value || !code.value) {
    uni.showToast({ title: '请输入手机号和验证码', icon: 'none' })
    return
  }
  if (!/^1\d{10}$/.test(phone.value)) {
    uni.showToast({ title: '手机号格式不正确', icon: 'none' })
    return
  }
  if (isLogging.value) return
  isLogging.value = true
  uni.showLoading({ title: '登录中...' })
  try {
    const token = await smsLogin(phone.value, code.value)
    uni.setStorageSync('token', token)
    // 先跳转再建连：即使 connect 失败也不阻塞页面跳转，message 页 onShow 会自动补建
    uni.showToast({ title: '登录成功', icon: 'success' })
    uni.switchTab({ url: '/pages/message/message' })
    connect()
  } catch (e) {
    // 错误提示已由 request 统一处理
  } finally {
    uni.hideLoading()
    isLogging.value = false
  }
}

const startCountdown = () => {
  counting.value = 60
  timer = setInterval(() => {
    counting.value--
    if (counting.value <= 0) {
      clearInterval(timer)
      timer = null
    }
  }, 1000)
}

onLoad(() => {
  redirectIfLoggedIn()
})

onUnload(() => {
  if (timer) {
    clearInterval(timer)
    timer = null
  }
})
</script>

<template>
  <view class="login-page">
    <view class="status-bar-placeholder"></view>

    <view class="center-box">
      <!-- 欢迎标题，让页面不那么空 -->
      <view class="welcome-title">欢迎登录</view>
      <view class="welcome-subtitle">请输入手机号完成登录或注册</view>

      <view class="form">
        <uni-easyinput
            class="custom-input"
            v-model="phone"
            type="number"
            :maxlength="11"
            placeholder="请输入手机号"
        />
        <view class="code-row">
          <uni-easyinput
              class="custom-input code-input"
              v-model="code"
              type="number"
              :maxlength="6"
              placeholder="验证码"
          />
          <button class="get-code" size="mini" @click="sendCode" :disabled="counting">
            {{ counting > 0 ? counting + 's' : '获取验证码' }}
          </button>
        </view>
        <button class="login-btn" type="primary" @click="login">登录 / 注册</button>
      </view>
    </view>
  </view>
</template>

<style scoped>
/* 页面整体背景 */
.login-page {
  min-height: 100vh;
  background-color: #f7f9fc; /* 稍微带点蓝灰的背景，比纯白好看 */
  padding-left: 10px;
  padding-right: 10px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: flex-start; /* 垂直方向改为靠上 */
  padding-top: 15%;
  box-sizing: border-box;
}

/* 登录页背景不是纯白，状态栏占位块跟随页面背景 */
.login-page .status-bar-placeholder {
  background-color: #f7f9fc;
}

.center-box {
  width: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 0 40rpx; /* 两侧留白 */
  box-sizing: border-box;
}

.welcome-title {
  font-size: 48rpx;
  font-weight: bold;
  color: #333333;
  margin-bottom: 12rpx;
  width: 100%;
  text-align: center;
}

.welcome-subtitle {
  font-size: 28rpx;
  color: #999999;
  margin-bottom: 60rpx;
  width: 100%;
  text-align: center;
}

.form {
  width: 100%;
}

/* 美化 uni-easyinput 的输入框 */
.custom-input {
  margin-bottom: 30rpx;
}

/* 深度选择器：修改 uni-easyinput 的内部样式使其变高 */
:deep(.uni-easyinput__content) {
  height: 96rpx !important;
  border-radius: 16rpx !important;
  background-color: #ffffff !important;
  border: 1rpx solid #e5e5e5 !important;
  padding: 0 24rpx !important;
}

:deep(.uni-easyinput__content-input) {
  height: 100% !important;
  font-size: 32rpx !important;
}

/* 验证码行 */
.code-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 50rpx;
}

.code-input {
  flex: 1;
  margin-bottom: 0; /* 消除默认的 margin-bottom */
  margin-right: 20rpx;
}

.get-code {
  height: 96rpx !important; /* 和输入框等高 */
  line-height: 96rpx !important;
  padding: 0 30rpx !important;
  font-size: 28rpx !important;
  background-color: #ffffff !important;
  color: #007aff !important;
  border: 1rpx solid #007aff !important;
  border-radius: 16rpx !important;
  margin: 0 !important;
}

.get-code[disabled] {
  color: #b0b0b0 !important;
  border-color: #dcdcdc !important;
  background-color: #f5f5f5 !important;
}

/* 登录按钮 */
.login-btn {
  height: 96rpx !important;
  line-height: 96rpx !important;
  border-radius: 16rpx !important;
  font-size: 34rpx !important;
  font-weight: 500;
  box-shadow: 0 8rpx 20rpx rgba(0, 122, 255, 0.25);
  background: linear-gradient(90deg, #007aff, #338cff) !important;
  border: none !important;
}
</style>