/**
 * 对象存储资源回显地址解析（对齐 frontend/src/utils/file.js）。
 * - 绝对地址 http(s)://... 原样返回
 * - 本地临时路径 blob:/file:/... 原样返回
 * - 已带 /files/ 前缀原样返回
 * - 裸 key（如 avatar/8/xx.jpg）拼成 /files/avatar/8/xx.jpg，走 Vite 代理到后端 8081
 */
export function resolveFileUrl(path?: string | null): string {
  if (!path) return ''
  if (/^https?:\/\//.test(path)) return path
  if (/^(blob|file|wxfile|content|path):/.test(path)) return path
  if (path.startsWith('/files/')) return path
  if (path.startsWith('/')) return path
  return '/files/' + path
}
