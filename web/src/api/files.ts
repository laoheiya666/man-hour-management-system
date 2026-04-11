import http from './http'

export interface UploadResult {
  hash: string
  objectKey?: string
  url?: string
}

export async function uploadFile(file: File) {
  const form = new FormData()
  form.append('file', file)
  const { data } = await http.post<UploadResult>('/api/files/upload', form, {
    // 数 GB 单文件慢传：0 表示 axios 不主动超时（仍受浏览器/代理限制）
    timeout: 0,
    transformRequest: [
      (body, headers) => {
        if (body instanceof FormData) {
          delete headers['Content-Type']
        }
        return body
      },
    ],
  })
  return data
}
