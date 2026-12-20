<script setup>
import { onLaunch, onShow } from '@dcloudio/uni-app'
import { useMessageStore } from './stores/message.js'
import { resume } from './utils/ws.js'

// 应用启动即实例化全局消息 store，使其注册唯一全局 WS 回调，
// 全局推送与页面生命周期完全解耦（任意页面收消息都更新未读/角标）
onLaunch(() => {
  useMessageStore()
})

// 从后台切回前台：重建 WebSocket。
// 后台期间 JS 被冻结、心跳停摆，连接多已被系统断开，但前端 connected 标志
// 可能仍是 true（假连接），单靠页面 onShow 里的 connect() 会被挡掉。
// 这里无条件重建，服务端随之重新打印"用户上线"。
onShow(() => {
  resume()
})
</script>

<template>

</template>

<style>
/* 自定义导航栏（navigationStyle: custom）时窗体是沉浸式的，内容会顶到状态栏下面。
   统一用这个占位块把顶部状态栏高度让出来：
   - App 端 var(--status-bar-height) 是手机实际状态栏高度
   - H5 端该变量为 0，占位块自动消失，不影响浏览器布局 */
.status-bar-placeholder {
  height: var(--status-bar-height);
  background-color: #ffffff;
  flex-shrink: 0;
}
</style>