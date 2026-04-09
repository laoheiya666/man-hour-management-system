import http from './http'

export interface AnnouncementStats {
  totalViewEvents?: number
  uniqueViewers?: number
  confirmedReaders?: number
}

export interface AnnouncementAttachment {
  name: string
  objectKey: string
  url?: string
  hash?: string
}

export interface AnnouncementRow {
  id: number
  title: string
  content: string
  mandatory?: boolean
  pinned?: boolean
  sortLevel?: number
  requireConfirm?: boolean
  updateTime?: string
  stats?: AnnouncementStats
  attachments?: AnnouncementAttachment[]
}

export interface MandatoryBlockingBrief {
  id: number
  title?: string
  pinned?: boolean
  sortLevel?: number
}

export interface MandatoryCheckResult {
  mustRead: boolean
  blocking?: MandatoryBlockingBrief | null
}

export async function listAnnouncements(params: {
  page?: number
  size?: number
  keyword?: string
  mandatory?: boolean
  withStats?: boolean
}) {
  const { data } = await http.get<{
    content?: AnnouncementRow[]
    records?: AnnouncementRow[]
    total?: number
  }>('/api/announcements', { params })
  return data
}

export async function getAnnouncement(id: number, params?: { withStats?: boolean }) {
  const { data } = await http.get<AnnouncementRow>(`/api/announcements/${id}`, { params })
  return data
}

export async function mandatoryCheck() {
  const { data } = await http.get<MandatoryCheckResult>('/api/announcements/mandatory-check')
  return data
}

export async function createAnnouncement(body: {
  title: string
  content: string
  mandatory?: boolean
  pinned?: boolean
  sortLevel?: number
  requireConfirm?: boolean
  attachments?: AnnouncementAttachment[] | null
}) {
  const { data } = await http.post<AnnouncementRow>('/api/announcements', body)
  return data
}

export async function updateAnnouncement(
  id: number,
  body: {
    title: string
    content: string
    mandatory?: boolean
    pinned?: boolean
    sortLevel?: number
    requireConfirm?: boolean
    attachments?: AnnouncementAttachment[] | null
  }
) {
  const { data } = await http.put<AnnouncementRow>(`/api/announcements/${id}`, body)
  return data
}

export async function markAnnouncementRead(id: number) {
  await http.post(`/api/announcements/${id}/read`)
}

export async function recordAnnouncementView(id: number) {
  await http.post(`/api/announcements/${id}/view`)
}

export async function getAnnouncementStats(id: number) {
  const { data } = await http.get<AnnouncementStats>(`/api/announcements/${id}/stats`)
  return data
}

export async function listAnnouncementReaders(id: number, params: { page?: number; size?: number }) {
  const { data } = await http.get<{ content?: unknown[]; records?: unknown[]; total?: number }>(
    `/api/announcements/${id}/readers`,
    { params }
  )
  return data
}
