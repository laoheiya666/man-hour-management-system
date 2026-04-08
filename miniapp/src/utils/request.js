import { useUserStore } from '@/stores/user'
import { API_BASE_URL } from '@/config/env'

function buildHeaders(extra = {}) {
  const store = useUserStore()
  const headers = {
    'Content-Type': 'application/json',
    ...extra
  }
  if (store.token) {
    headers.Authorization = `Bearer ${store.token}`
  }
  return headers
}

/**
 * 封装 uni.request，自动拼接 API_BASE_URL 与 Authorization
 */
export function request(options) {
  const { url, method = 'GET', data, header, timeout = 30000 } = options
  const fullUrl = url.startsWith('http') ? url : `${API_BASE_URL}${url.startsWith('/') ? '' : '/'}${url}`

  return new Promise((resolve, reject) => {
    uni.request({
      url: fullUrl,
      method,
      data,
      header: buildHeaders(header),
      timeout,
      success: (res) => {
        const { statusCode, data: body } = res
        if (statusCode >= 200 && statusCode < 300) {
          let out = body
          if (out && typeof out === 'object' && 'code' in out && out.code !== 0) {
            reject(new Error(out.message || '请求失败'))
            return
          }
          if (out && typeof out === 'object' && out.code === 0 && 'data' in out) {
            out = out.data
          }
          resolve(out)
        } else {
          reject(new Error(typeof body === 'string' ? body : JSON.stringify(body || { statusCode })))
        }
      },
      fail: (err) => reject(err)
    })
  })
}

export function get(url, data, options = {}) {
  return request({ url, method: 'GET', data, ...options })
}

export function post(url, data, options = {}) {
  return request({ url, method: 'POST', data, ...options })
}
