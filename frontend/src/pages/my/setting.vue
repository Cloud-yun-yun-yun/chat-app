<script setup>
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import Avatar from "../../components/avatar/avatar.vue";
import { getCurrentUser, updateCurrentUser, uploadAvatar, logout } from '../../api/bussiness.js'
import { resolveFileUrl } from '../../utils/file.js'
import { disconnect } from '../../utils/ws.js'

const user = ref(null)
const nickname = ref('')
const avatar = ref('')
const phone = ref('')

// 是否显示编辑弹窗、编辑的字段类型
const showForm = ref(false)
const editType = ref('') // 'nickname' | 'phone'
const editValue = ref('')

// 进入页面时拉取用户信息并回显
const loadUser = async () => {
  try {
    const data = await getCurrentUser()
    user.value = data
    nickname.value = data.nickname || ''
    avatar.value = data.avatar || ''
    phone.value = data.phone || ''
  } catch (e) {
    // 错误提示已由 request 统一处理
  }
}

onShow(() => {
  loadUser()
})

// 返回上一页事件
const goBack = () => {
  if (getCurrentPages().length <= 1) {
    uni.switchTab({ url: "/pages/my/my" })
    return
  }
  uni.navigateBack()
};

// 点击头像：直接选择本地文件上传
const chooseAvatar = () => {
  uni.chooseImage({
    count: 1,
    sizeType: ['compressed'],
    sourceType: ['album', 'camera'],
    success: async (res) => {
      const filePath = res.tempFilePaths[0]
      if (!filePath) return
      uni.showLoading({ title: '上传中...' })
      try {
        const url = await uploadAvatar(filePath)
        avatar.value = resolveFileUrl(url)
        uni.showToast({ title: '头像已更新', icon: 'success' })
      } catch (e) {
        // 错误提示已由 uploadAvatar 统一处理
      } finally {
        uni.hideLoading()
      }
    },
  })
};

// 点击昵称：弹出只包含昵称的表单
const openNicknameForm = () => {
  editType.value = 'nickname'
  editValue.value = nickname.value
  showForm.value = true
};

// 点击手机号：弹出只包含手机号的表单（后端返回的是脱敏号，需重新输入完整手机号）
const openPhoneForm = () => {
  editType.value = 'phone'
  editValue.value = ''
  showForm.value = true
};

// 关闭表单
const closeForm = () => {
  showForm.value = false
  editType.value = ''
  editValue.value = ''
};

// 保存表单
const saveForm = async () => {
  const value = editValue.value.trim()
  if (editType.value === 'nickname') {
    if (!value) {
      uni.showToast({ title: '昵称不能为空', icon: 'none' })
      return
    }
  } else if (editType.value === 'phone') {
    if (!/^1\d{10}$/.test(value)) {
      uni.showToast({ title: '手机号格式不正确', icon: 'none' })
      return
    }
  }
  const payload = editType.value === 'nickname'
    ? { nickname: value }
    : { phone: value }
  uni.showLoading({ title: '保存中...' })
  try {
    await updateCurrentUser(payload)
    showForm.value = false
    editType.value = ''
    editValue.value = ''
    uni.showToast({ title: '保存成功', icon: 'success' })
    loadUser()
  } catch (e) {
    // 错误提示已由 request 统一处理
  } finally {
    uni.hideLoading()
  }
};

// 退出登录事件
const handleLogout = () => {
  uni.showModal({
    title: '提示',
    content: '确定要退出登录吗？',
    success: async function (res) {
      if (!res.confirm) return
      try {
        const token = uni.getStorageSync('token')
        if (token) {
          await logout(token)
        }
      } catch (e) {
        // 即使退出接口失败也继续本地清理
      }
      uni.removeStorageSync('token')
      uni.showToast({ title: '已退出登录', icon: 'none' })
      disconnect()
      setTimeout(() => {
        uni.reLaunch({ url: '/pages/login/login' })
      }, 500)
    }
  });
};
</script>

<template>
  <view class="setting-page">
    <view class="status-bar-placeholder"></view>

    <!-- 顶部导航栏 -->
    <view class="nav-bar">
      <view class="back-btn" @click="goBack">
        <uni-icons type="left" size="24" color="#333"></uni-icons>
      </view>
      <text class="nav-title">设置</text>
      <!-- 右侧占位，保证标题居中 -->
      <view class="nav-right"></view>
    </view>

    <!-- 设置列表区 -->
    <view class="page-head">
      <view class="setting-item" @click="chooseAvatar">
        <text class="item-label">头像</text>
        <view class="item-value">
          <avatar :user="user" :avatar="avatar" :nickname="nickname" size="80" />
        </view>
      </view>

      <view class="setting-item" @click="openNicknameForm">
        <text class="item-label">昵称</text>
        <view class="item-value">
          <text class="value-text">{{ nickname || '未设置' }}</text>
          <uni-icons type="right" size="18" color="#c7c7cc"></uni-icons>
        </view>
      </view>

      <view class="setting-item" @click="openPhoneForm">
        <text class="item-label">手机号</text>
        <view class="item-value">
          <text class="value-text">{{ phone || '未设置' }}</text>
          <uni-icons type="right" size="18" color="#c7c7cc"></uni-icons>
        </view>
      </view>
    </view>

    <!-- 底部退出按钮 -->
    <view class="page-foot">
      <text class="logout-text" @click="handleLogout">退出登录</text>
    </view>

    <!-- 编辑表单弹窗 -->
    <view v-if="showForm" class="form-mask" @click="closeForm">
      <view class="form-panel" @click.stop>
        <text class="form-title">{{ editType === 'nickname' ? '修改昵称' : '修改手机号' }}</text>
        <input
          v-model="editValue"
          class="form-input"
          :placeholder="editType === 'nickname' ? '请输入昵称' : '请输入手机号'"
          :maxlength="editType === 'phone' ? 11 : 20"
        />
        <view class="form-btns">
          <view class="form-btn form-btn-cancel" @click="closeForm">取消</view>
          <view class="form-btn form-btn-save" @click="saveForm">保存</view>
        </view>
      </view>
    </view>
  </view>
</template>

<style scoped>
/* 页面整体背景 */
.setting-page {
  min-height: 100vh;
  background-color: #f7f7f7;
  display: flex;
  flex-direction: column;
}

/* --- 顶部导航栏 --- */
.nav-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 88rpx;
  background-color: #ffffff;
  padding: 0 20rpx;
}

.back-btn {
  width: 60rpx;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
}

.nav-title {
  font-size: 34rpx;
  font-weight: 600;
  color: #000000;
}

/* 占位元素，让标题在视觉上居中 */
.nav-right {
  width: 60rpx;
}

/* --- 设置列表区 --- */
.page-head {
  background-color: #ffffff;
  margin-top: 20rpx; /* 与导航栏隔开，产生卡片感 */
  padding: 0 40rpx;
}

/* 列表项基础样式 */
.setting-item {
  display: flex;
  justify-content: space-between; /* 左右两端对齐 */
  align-items: center;
  height: 110rpx; /* 列表项高度 */
  border-bottom: 1rpx solid #eeeeee;
}

/* 最后一个列表项去掉底边框 */
.setting-item:last-child {
  border-bottom: none;
}

/* 左侧文字 */
.item-label {
  font-size: 32rpx;
  color: #333333;
}

/* 右侧容器（包裹文字和箭头） */
.item-value {
  display: flex;
  align-items: center;
  gap: 10rpx; /* 文字和箭头之间的间距 */
}

/* 右侧文本值 */
.value-text {
  font-size: 32rpx;
  color: #888888; /* 灰色弱化显示 */
}

/* --- 底部退出按钮 --- */
.page-foot {
  margin-top: 40rpx;
  background-color: #ffffff;
  height: 110rpx;
  display: flex;
  align-items: center;
  justify-content: center;
}

.logout-text {
  font-size: 34rpx;
  color: #e64340; /* 微信标准红色 */
  cursor: pointer;
}

/* --- 编辑表单弹窗 --- */
.form-mask {
  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  bottom: 0;
  background-color: rgba(0, 0, 0, 0.45);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 999;
}

.form-panel {
  width: 600rpx;
  background-color: #ffffff;
  border-radius: 20rpx;
  padding: 40rpx 36rpx 30rpx;
  display: flex;
  flex-direction: column;
  gap: 30rpx;
}

.form-title {
  font-size: 34rpx;
  font-weight: 600;
  color: #333333;
  text-align: center;
}

.form-input {
  height: 92rpx;
  background-color: #f5f5f5;
  border-radius: 12rpx;
  padding: 0 24rpx;
  font-size: 32rpx;
  color: #333333;
}

.form-btns {
  display: flex;
  justify-content: space-between;
  gap: 24rpx;
}

.form-btn {
  flex: 1;
  height: 88rpx;
  border-radius: 12rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 32rpx;
}

.form-btn-cancel {
  background-color: #f5f5f5;
  color: #666666;
}

.form-btn-save {
  background-color: #007aff;
  color: #ffffff;
}
</style>