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
    timeout: 600_000,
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
