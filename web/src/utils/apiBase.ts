/**
 * 后端 HTTP API 根地址（无尾斜杠）。
 * 未配置环境变量时使用空串，请求走当前页面同源（开发时由 Vite 代理到后端），
 * 避免局域网用 IP 访问页面时仍请求 http://localhost:8080（会打到访问者本机）。
 */
export function getApiBase(): string {
  const v = import.meta.env.VITE_API_BASE
  if (v != null && String(v).trim() !== '') {
    return String(v).replace(/\/$/, '')
  }
  return ''
}

/** WebSocket 根地址（无尾斜杠，含 ws: / wss:）。未配置时与当前页面主机一致（走 Vite WS 代理）。 */
export function getWsBase(): string {
  const v = import.meta.env.VITE_WS_BASE
  if (v != null && String(v).trim() !== '') {
    return String(v).replace(/\/$/, '')
  }
  if (typeof window === 'undefined') {
    return 'ws://127.0.0.1:5173'
  }
  const proto = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
  return `${proto}//${window.location.host}`
}

/** 用于拼接相对路径资源（如 /api/files/...）：与 getApiBase() 一致，空时退回 window.origin */
export function getPublicResourceOrigin(): string {
  const b = getApiBase()
  if (b) return b
  if (typeof window !== 'undefined') return window.location.origin
  return ''
}
