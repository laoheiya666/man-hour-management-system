import axios, { type AxiosInstance, type InternalAxiosRequestConfig } from 'axios'
import router from '@/router'
import { getToken, setToken } from '@/utils/token'
import { triggerUnauthorized } from '@/utils/authEvents'

const baseURL = import.meta.env.VITE_API_BASE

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
