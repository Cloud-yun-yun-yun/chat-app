<script setup>
import { computed } from 'vue'
import { resolveFileUrl } from '../../utils/file.js'

const props = defineProps({
  // 传整个对象（含 nickname / avatar 字段）最省事，也可单独传 nickname/avatar
  user: { type: Object, default: null },
  nickname: { type: String, default: '' },
  avatar: { type: String, default: '' },
  // 圆形头像边长（rpx），与 750 设计稿对齐
  size: { type: Number, default: 88 },
  // 个人中心大头像的白色描边圆环
  ring: { type: Boolean, default: false },
})

const src = computed(() => resolveFileUrl(props.avatar || props.user?.avatar || ''))
const name = computed(() => props.nickname || props.user?.nickname || '成员')
const letter = computed(() => (name.value.trim() ? name.value.trim()[0] : '?'))

const boxStyle = computed(() => ({
  width: props.size + 'rpx',
  height: props.size + 'rpx',
}))
const textStyle = computed(() => ({
  fontSize: Math.round(props.size * 0.4) + 'rpx',
}))
</script>

<template>
  <view class="y-avatar" :class="{ 'y-avatar-ring': ring }" :style="boxStyle">
    <image v-if="src" class="y-avatar-img" :src="src" mode="aspectFill" />
    <text v-else class="y-avatar-text" :style="textStyle">{{ letter }}</text>
  </view>
</template>

<style scoped>
.y-avatar {
  position: relative;
  flex-shrink: 0;
  border-radius: 50%;
  overflow: hidden;
  background-color: #dce9ff;
  display: flex;
  align-items: center;
  justify-content: center;
}
.y-avatar-img {
  width: 100%;
  height: 100%;
}
.y-avatar-text {
  color: #007aff;
  font-weight: bold;
}
.y-avatar-ring {
  border: 4rpx solid #ffffff;
  box-shadow: 0 6rpx 20rpx rgba(0, 122, 255, 0.15);
}
</style>