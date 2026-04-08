/** 将后端返回的文件访问地址转为浏览器可用绝对 URL（兼容相对路径 /api/files/...） */
export function resolveFileUrl(url: string | null | undefined): string {
  if (!url) return ''
  if (/^https?:\/\//i.test(url)) return url
  const base = (import.meta.env.VITE_API_BASE as string)?.replace(/\/$/, '') || ''
  const path = url.startsWith('/') ? url : `/${url}`
  return `${base}${path}`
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
  return ['mp4', 'webm', 'ogg', 'mov', 'm4v'].includes(e)
}

export function isPdfName(name: string | undefined, contentType?: string | null): boolean {
  if (contentType && contentType.includes('pdf')) return true
  return extOf(name) === 'pdf'
}

/** 触发浏览器下载（同源时 download 文件名更易生效） */
export function triggerFileDownload(url: string, filename?: string | null) {
  if (!url) return
  const a = document.createElement('a')
  a.href = url
  a.rel = 'noopener'
  a.target = '_blank'
  if (filename) a.setAttribute('download', filename)
  document.body.appendChild(a)
  a.click()
  document.body.removeChild(a)
}
