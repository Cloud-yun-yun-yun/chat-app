// 多端接口地址配置。
// H5：继续使用 vite.config.js 里的 /api、/files 代理，WebSocket 直连本机后端。
// App：模拟器里的 localhost 指向模拟器自己，必须换成电脑可达地址。
//   - Android Studio AVD：10.0.2.2
//   - MuMu / 雷电等：电脑局域网 IP（ipconfig 查看，如 192.168.1.100）
// 改下面的 APP_HOST 即可，后端需监听 0.0.0.0 并放行 8081 / 8878 端口。
// 当前为 MuMu 模拟器配置：使用电脑 WLAN 的局域网 IP。

// #ifdef H5
export const API_BASE = ''
export const FILE_BASE = ''
export const WS_BASE = 'ws://' + location.hostname + ':8878'
// #endif

// #ifndef H5
const APP_HOST = '172.18.52.194'
export const API_BASE = 'http://' + APP_HOST + ':8081'
export const FILE_BASE = API_BASE
export const WS_BASE = 'ws://' + APP_HOST + ':8878'
// #endif

export function apiUrl(path) {
  if (!path) return path
  if (/^https?:\/\//.test(path)) return path
  return API_BASE + path
}
