import { useUserStore } from '@/stores/user'
import { API_BASE_URL } from '@/config/env'

const UPLOAD_PATH = '/api/files/upload'

/**
 * multipart 上传，携带 Authorization: Bearer <token>
 */
export function uploadFile(filePath, formData = {}, options = {}) {
  const store = useUserStore()
  const url = `${API_BASE_URL}${UPLOAD_PATH}`
  const header = {
    ...(options.header || {})
  }
  if (store.token) {
    header.Authorization = `Bearer ${store.token}`
  }

  return new Promise((resolve, reject) => {
    uni.uploadFile({
      url,
      filePath,
      name: options.name || 'file',
      formData,
      header,
      // 大文件慢传（数 GB）：毫秒；过小会在传完前报 fail
      timeout: options.timeout ?? 86400000,
      success: (res) => {
        const { statusCode, data } = res
        if (statusCode >= 200 && statusCode < 300) {
          try {
            let parsed = typeof data === 'string' ? JSON.parse(data) : data
            if (parsed && typeof parsed === 'object' && 'code' in parsed && parsed.code !== 0) {
              reject(new Error(parsed.message || '上传失败'))
              return
            }
            if (parsed && typeof parsed === 'object' && parsed.code === 0 && 'data' in parsed) {
              parsed = parsed.data
            }
            resolve(parsed)
          } catch {
            resolve(data)
          }
        } else {
          reject(new Error(data || `HTTP ${statusCode}`))
        }
      },
      fail: reject
    })
  })
}
