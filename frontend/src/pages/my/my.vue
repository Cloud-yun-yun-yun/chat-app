<script setup>
import { ref } from 'vue'
import { onShow, onUnload } from '@dcloudio/uni-app'
import { sendSmsCode, smsLogin, logout, getCurrentUser, updateCurrentUser} from '../../api/bussiness.js'
import { disconnect } from '../../utils/ws.js'

const phone = ref('')
const code = ref('')
const counting = ref(0)
const userInfo = ref('')
const isLogging = ref(false)
const isSending = ref(false)
const isUpdate = ref(false)
const updateForm = ref({ nickname: '', password: '' })
let timer = null

const getUserInfo = async () => {
  const token = uni.getStorageSync('token')
  if (!token) {
    userInfo.value = ''
    return
  }
  try {
    const user = await getCurrentUser()
    userInfo.value = user || ''
  } catch (e) {
    userInfo.value = ''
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
// 点击"修改信息"：打开弹窗，昵称预填当前值
const update = () => {
  updateForm.value = {
    nickname: userInfo.value.nickname || '',
    password: '',
  }
  isUpdate.value = true
}

// 提交修改：昵称/密码至少填一项
const submitUpdate = async () => {
  const { nickname, password } = updateForm.value
  if (!nickname && !password) {
    uni.showToast({ title: '昵称或密码至少填写一项', icon: 'none' })
    return
  }
  try {
    await updateCurrentUser({
      nickname: nickname || undefined,
      password: password || undefined,
    })
    isUpdate.value = false
    await getUserInfo()
    uni.showToast({ title: '修改成功', icon: 'success' })
  } catch (e) {
    // 错误提示已由 request 统一处理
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
    await getUserInfo()
    uni.showToast({ title: '登录成功', icon: 'success' })
  } catch (e) {
    // 错误提示已由 request 统一处理
  } finally {
    uni.hideLoading()
    isLogging.value = false
  }
}

const clickLogout = async () => {
  uni.showModal(
      {
        title: '提示',
        content: '确定要退出登录吗？',
        success: async (res)=>{
          if(res.confirm){
            const token = uni.getStorageSync('token')
            try {
              await logout(token)
            } catch (e) {
              // 网络异常也允许本地退出
            }
            uni.removeStorageSync('token')
            disconnect() // 断开 WebSocket，清空旧会话的订阅
            userInfo.value = ''
            uni.showToast({ title: '已退出登录', icon: 'none' })
          }
        }
      })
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

onShow(() => {
  getUserInfo()
})

onUnload(() => {
  if (timer) {
    clearInterval(timer)
    timer = null
  }
})
</script>

<template>
  <view class="my-page">
    <!-- 已登录：居中展示头像和昵称 -->
    <view v-if="userInfo" class="center-box logged-in-box">
      <view class="avatar">
        <image v-if="userInfo.avatar" class="avatar-img" :src="userInfo.avatar" mode="aspectFill" />
        <text v-else class="avatar-text">{{ userInfo.nickname ? userInfo.nickname[0] : '我' }}</text>
      </view>
      <text class="nickname">{{ userInfo.nickname }}</text>
      <view class="button">
        <button class="update" @click="update">修改信息</button>
        <button class="logout" @click="clickLogout">退出登录</button>
      </view>
    </view>
    <view v-else class="center-box login-box">
      <!-- 增加一个欢迎标题，让页面不那么空 -->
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

    <!-- 修改信息弹窗 -->
    <view v-if="isUpdate" class="modal-mask">
      <view class="modal-card">
        <view class="modal-title">修改信息</view>
        <view class="modal-form">
          <uni-easyinput
              class="custom-input"
              v-model="updateForm.nickname"
              maxlength="30"
              placeholder="昵称"
          />
          <uni-easyinput
              class="custom-input"
              v-model="updateForm.password"
              type="password"
              maxlength="20"
              placeholder="新密码（留空则不修改）"
          />
        </view>
        <view class="modal-buttons">
          <button class="modal-cancel" @click="isUpdate = false">取消</button>
          <button class="modal-confirm" type="primary" @click="submitUpdate">保存</button>
        </view>
      </view>
    </view>

  </view>
</template>

<style>
/* 页面整体背景 */
.my-page {
  min-height: 100vh;
  background-color: #f7f9fc; /* 稍微带点蓝灰的背景，比纯白好看 */
  padding-left: 10px;
  padding-right: 10px;
  display: flex;
  flex-direction: column;
  align-items: center;
  /* 水平居中 */
  justify-content: flex-start; /* 垂直方向改为靠上 */
  padding-top: 10%;
  box-sizing: border-box;
}

.center-box {
  width: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
}

/* ---- 已登录视图保持原来的居中 ---- */
.logged-in-box {
  justify-content: center;
  padding-top: 30vh;
}

.avatar {
  width: 160rpx;
  height: 160rpx;
  border-radius: 50%;
  background-color: #dce9ff;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  border: 4rpx solid #ffffff;
  box-shadow: 0 6rpx 20rpx rgba(0, 122, 255, 0.15);
}

.avatar-img {
  width: 100%;
  height: 100%;
}

.avatar-text {
  font-size: 64rpx;
  color: #007aff;
  font-weight: bold;
}

.nickname {
  margin-top: 24rpx;
  font-size: 34rpx;
  font-weight: bold;
  color: #333333;
}

.button{
  display: flex;
  gap:10px;
}

.update{
  margin-bottom: 10px;
  margin-top:10px;
}
.logout {
  margin-bottom: 10px;
  margin-top:10px;
}

/* ---- 未登录视图 (登录表单) ---- */
.login-box {
  padding: 0 40rpx; /* 两侧留白 */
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

/* ---- 修改信息弹窗 ---- */
.modal-mask {
  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  bottom: 0;
  background-color: rgba(0, 0, 0, 0.5);
  z-index: 1000;
  display: flex;
  align-items: center;
  justify-content: center;
}

.modal-card {
  width: 82%;
  background-color: #ffffff;
  border-radius: 24rpx;
  padding: 48rpx 40rpx 32rpx;
  box-sizing: border-box;
}

.modal-title {
  font-size: 36rpx;
  font-weight: bold;
  color: #333333;
  text-align: center;
  margin-bottom: 40rpx;
}

.modal-form .custom-input {
  margin-bottom: 30rpx;
}

.modal-buttons {
  display: flex;
  gap: 20rpx;
  margin-top: 10rpx;
}

.modal-cancel {
  flex: 1;
  height: 88rpx !important;
  line-height: 88rpx !important;
  border-radius: 16rpx !important;
  font-size: 32rpx !important;
  background-color: #f5f6f8 !important;
  color: #666666 !important;
  border: none !important;
  margin: 0;
}

.modal-confirm {
  flex: 1;
  height: 88rpx !important;
  line-height: 88rpx !important;
  border-radius: 16rpx !important;
  font-size: 32rpx !important;
  background: linear-gradient(90deg, #007aff, #338cff) !important;
  border: none !important;
  margin: 0;
}
</style>