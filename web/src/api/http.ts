import axios, { type AxiosInstance, type InternalAxiosRequestConfig } from 'axios'
import router from '@/router'
import { getToken, setToken } from '@/utils/token'
import { triggerUnauthorized } from '@/utils/authEvents'
import { getApiBase } from '@/utils/apiBase'
import { useAuthStore } from '@/stores/auth'

const baseURL = getApiBase()

export const http: AxiosInstance = axios.create({
  baseURL,
  timeout: 30000,
  headers: { 'Content-Type': 'application/json' },
})

http.interceptors.request.use((config: InternalAxiosRequestConfig) => {
  const token = getToken()
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  // FormData 必须由浏览器自动写入 multipart boundary；保留默认 application/json 会导致服务端收不到 file 字段
  if (config.data instanceof FormData) {
    const h = config.headers
    if (h && typeof (h as { delete?: (k: string) => void }).delete === 'function') {
      ;(h as { delete: (k: string) => void }).delete('Content-Type')
    } else if (h) {
      delete (h as unknown as Record<string, string>)['Content-Type']
      delete (h as unknown as Record<string, string>)['content-type']
    }
    // 未单独指定时避免继承全局 30s，大文件 multipart 会先被客户端掐断
    if (config.timeout === undefined) {
      config.timeout = 0
    }
  }
  return config
})

http.interceptors.response.use(
  (res) => {
    const body = res.data as { code?: number; message?: string; data?: unknown }
    if (body && typeof body === 'object' && 'code' in body && body.code !== undefined && body.code !== 0) {
      return Promise.reject(new Error(body.message || '请求失败'))
    }
    if (body && typeof body === 'object' && body.code === 0 && 'data' in body) {
      res.data = body.data as typeof res.data
    }
    return res
  },
  (err) => {
    const status = err?.response?.status
    const data = err?.response?.data as { code?: number; message?: string } | undefined
    if (status === 403 && data?.code === 403 && typeof data.message === 'string' && data.message.includes('封禁')) {
      setToken(null)
      try {
        useAuthStore().clearSession()
      } catch {
        /* Pinia 未就绪时忽略 */
      }
      const msg = encodeURIComponent(data.message.slice(0, 300))
      router.replace({ path: '/login', query: { banned: '1', reason: msg } })
      return Promise.reject(err)
    }
    if (status === 401) {
      setToken(null)
      triggerUnauthorized()
      const redirect = router.currentRoute.value.fullPath
      if (!redirect.startsWith('/login')) {
        router.replace({ path: '/login', query: { redirect } })
      }
    }
    return Promise.reject(err)
  }
)

export default http
