// 对象存储资源的回显地址解析。
// 数据里可能存三种形态，统一拼装成可回显地址：
//  - 绝对地址 http(s)://...     -> 原样返回（兼容旧数据）
//  - 已有前缀 /files/{key}      -> H5 原样返回，App 拼上后端地址
//  - 裸 key avatar/8/xx.jpg     -> 拼成 /files/avatar/8/xx.jpg
//  - 本地临时路径 blob:/file:/wxfile:/content:/及以 / 开头的绝对路径
//    -> 原样返回（发送前乐观展示用，服务端返回后会被 /files/{key} 替换）
import { FILE_BASE } from './env.js'

export function resolveFileUrl(path) {
  if (!path) return ''
  if (/^https?:\/\//.test(path)) return path
  if (/^(blob|file|wxfile|content|path):/.test(path)) return path
  if (path.startsWith('/files/')) return FILE_BASE + path
  if (path.startsWith('/')) return path
  return FILE_BASE + '/files/' + path
}