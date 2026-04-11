import { getPublicResourceOrigin } from '@/utils/apiBase'

function apiFilesPublicPathname(pathname: string): boolean {
  return pathname === '/api/files/public' || pathname.endsWith('/api/files/public')
}

/** 将 loopback 上错误拼出来的绝对地址改为当前页面可访问的 API 根（兼容历史数据） */
function rewriteLoopbackApiFileUrl(absolute: string): string {
  try {
    const u = new URL(absolute)
    const loopback =
      u.hostname === 'localhost' || u.hostname === '127.0.0.1' || u.hostname === '[::1]'
    if (!loopback || !apiFilesPublicPathname(u.pathname)) return absolute
    const origin = getPublicResourceOrigin().replace(/\/$/, '')
    return `${origin}${u.pathname}${u.search}`
  } catch {
    return absolute
  }
}

/** 将后端返回的文件访问地址转为浏览器可用绝对 URL（兼容相对路径 /api/files/...） */
export function resolveFileUrl(url: string | null | undefined): string {
  if (!url) return ''
  const s = url.trim()
  if (/^https?:\/\//i.test(s)) {
    return rewriteLoopbackApiFileUrl(s)
  }
  const base = getPublicResourceOrigin().replace(/\/$/, '')
  const path = s.startsWith('/') ? s : `/${s}`
  return `${base}${path}`
}

/** 根据存储 objectKey 构造本地 / MinIO 统一代理访问地址 */
export function filePublicUrl(objectKey: string | null | undefined): string {
  if (!objectKey) return ''
  const base = getPublicResourceOrigin().replace(/\/$/, '')
  return `${base}/api/files/public?k=${encodeURIComponent(objectKey)}`
}

/** 公告/业务附件：优先 url，否则 objectKey */
export function attachmentResolvedUrl(att: { url?: string | null; objectKey?: string | null }): string {
  if (att.url) return resolveFileUrl(att.url)
  if (att.objectKey) return filePublicUrl(att.objectKey)
  return ''
}

export function extOf(name: string | undefined): string {
  if (!name || !name.includes('.')) return ''
  return name.split('.').pop()!.toLowerCase()
}

export function isImageName(name: string | undefined, contentType?: string | null): boolean {
  if (contentType && /^image\//i.test(contentType)) return true
  const e = extOf(name)
  return ['png', 'jpg', 'jpeg', 'gif', 'webp', 'bmp', 'svg'].includes(e)
}

export function isVideoName(name: string | undefined, contentType?: string | null): boolean {
  if (contentType && /^video\//i.test(contentType)) return true
  const e = extOf(name)
  return ['mp4', 'webm', 'ogg', 'mov', 'm4v', 'mkv', 'avi'].includes(e)
}

export function isPdfName(name: string | undefined, contentType?: string | null): boolean {
  if (contentType && contentType.includes('pdf')) return true
  return extOf(name) === 'pdf'
}

/** 净化为可写入 Content-Disposition / a[download] 的文件名片段 */
export function sanitizeFilenameForDownload(name: string | null | undefined): string | null {
  if (name == null || !String(name).trim()) return null
  let s = String(name).replace(/\\/g, '/').split('/').pop()!.trim()
  if (!s || s === '.' || s === '..') return null
  let out = ''
  for (let i = 0; i < s.length; i++) {
    const c = s.charCodeAt(i)
    if (c >= 32 && c !== 127) out += s[i]
  }
  s = out.trim()
  if (!s) return null
  if (s.length > 180) s = s.slice(0, 180)
  return s
}

/**
 * 从业务 url（/api/files/public?k=、或 MinIO 直链 …/bucket/objectKey…）解析 objectKey
 */
export function extractObjectKeyFromFileUrl(url: string | null | undefined): string | null {
  if (!url?.trim()) return null
  const raw = url.trim()
  try {
    const base = getPublicResourceOrigin().replace(/\/$/, '') || 'http://localhost'
    const u = new URL(raw, base)
    const k = u.searchParams.get('k')
    if (k) return k
    const segs = u.pathname.replace(/^\/+/, '').split('/').filter(Boolean)
    if (segs.length >= 2) {
      return segs.slice(1).join('/')
    }
  } catch {
    /* ignore */
  }
  return null
}

/**
 * 构造访问/下载用统一入口（由后端根据 fn、dl 设置 Content-Disposition，与上传时原始名一致）
 */
export function buildFileServeUrl(
  url: string | null | undefined,
  objectKey: string | null | undefined,
  originalName: string | null | undefined,
  mode: 'inline' | 'attachment',
): string {
  const base = getPublicResourceOrigin().replace(/\/$/, '')
  const k = (objectKey?.trim() || extractObjectKeyFromFileUrl(url || '')) ?? ''
  if (!k) {
    return resolveFileUrl(url || '')
  }
  const params = new URLSearchParams({ k })
  const fn = sanitizeFilenameForDownload(originalName)
  if (fn) params.set('fn', fn)
  if (mode === 'attachment') params.set('dl', '1')
  return `${base}/api/files/public?${params.toString()}`
}

/** 触发下载：经 /api/files/public?...&dl=1，跨域也能由响应头保存为原始文件名 */
export function triggerFileDownload(url: string, filename?: string | null, objectKey?: string | null) {
  if (!url && !objectKey?.trim()) return
  const href = buildFileServeUrl(url, objectKey ?? null, filename ?? null, 'attachment')
  const a = document.createElement('a')
  a.href = href
  a.rel = 'noopener'
  a.target = '_self'
  document.body.appendChild(a)
  a.click()
  document.body.removeChild(a)
}
