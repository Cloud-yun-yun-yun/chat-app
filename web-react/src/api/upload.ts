import { request } from '@/utils/request'
import type { UploadVO } from '@/types/api'

// ========== 对象存储模块 ==========

// 上传文件到对象存储：dir 指定存放目录（audio/image/file），返回 UploadVO { key, url }
export const uploadToObjectStorage = (file: File, dir: string) => {
  const form = new FormData()
  form.append('dir', dir)
  // 带文件名上传，供服务端按 Content-Type/魔数识别格式
  form.append('file', file, file.name || 'voice.webm')
  return request<UploadVO>({ url: '/api/upload', method: 'POST', data: form })
}

// 上传语音文件：固定落到 audio 目录，返回 UploadVO
export const uploadAudio = (file: File) => uploadToObjectStorage(file, 'audio')

// 上传图片：固定落到 image 目录，返回 UploadVO
export const uploadImage = (file: File) => uploadToObjectStorage(file, 'image')

// 上传普通文件：固定落到 file 目录，返回 UploadVO
export const uploadFileAttachment = (file: File) => uploadToObjectStorage(file, 'file')
