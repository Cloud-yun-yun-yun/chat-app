// 对象存储资源的回显地址解析。
// 数据里可能存三种形态，统一在前端拼装成可回显的同源相对地址：
//  - 绝对地址 http(s)://...     -> 原样返回（兼容旧数据）
//  - 已有前缀 /files/{key}      -> 原样返回（对象存储同源代理方案）
//  - 裸 key avatar/8/xx.jpg     -> 拼成 /files/avatar/8/xx.jpg
export function resolveFileUrl(path) {
  if (!path) return ''
  if (/^https?:\/\//.test(path)) return path
  if (path.startsWith('/files/')) return path
  return '/files/' + path
}