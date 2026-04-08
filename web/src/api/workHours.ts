import http from './http'
import { getToken } from '@/utils/token'

export interface WorkHourEntry {
  id: number
  userId?: number
  username?: string
  userName?: string
  projectId?: number
  taskId?: number
  taskTitle?: string
  projectTitle?: string
  projectCreatedAt?: string
  taskAssignedAt?: string
  assigneeLabel?: string
  reworkRound?: number
  hours?: number
  workDate?: string
  remark?: string
  isRework?: boolean
}

export type WorkHourListParams = {
  page?: number
  size?: number
  userId?: number
  taskId?: number
  keyword?: string
  taskTitle?: string
  projectTitle?: string
  projectCreatedFrom?: string
  projectCreatedTo?: string
  taskAssignedFrom?: string
  taskAssignedTo?: string
  assigneeKeyword?: string
  reworkRound?: number
  hoursMin?: number
  hoursMax?: number
  remark?: string
  createdFrom?: string
  createdTo?: string
}

function appendWorkHourQuery(sp: URLSearchParams, params: WorkHourListParams) {
  if (params.page != null) sp.set('page', String(params.page))
  if (params.size != null) sp.set('size', String(params.size))
  if (params.userId != null) sp.set('userId', String(params.userId))
  if (params.taskId != null) sp.set('taskId', String(params.taskId))
  if (params.keyword) sp.set('keyword', params.keyword)
  if (params.taskTitle) sp.set('taskTitle', params.taskTitle)
  if (params.projectTitle) sp.set('projectTitle', params.projectTitle)
  if (params.projectCreatedFrom) sp.set('projectCreatedFrom', params.projectCreatedFrom)
  if (params.projectCreatedTo) sp.set('projectCreatedTo', params.projectCreatedTo)
  if (params.taskAssignedFrom) sp.set('taskAssignedFrom', params.taskAssignedFrom)
  if (params.taskAssignedTo) sp.set('taskAssignedTo', params.taskAssignedTo)
  if (params.assigneeKeyword) sp.set('assigneeKeyword', params.assigneeKeyword)
  if (params.reworkRound != null) sp.set('reworkRound', String(params.reworkRound))
  if (params.hoursMin != null) sp.set('hoursMin', String(params.hoursMin))
  if (params.hoursMax != null) sp.set('hoursMax', String(params.hoursMax))
  if (params.remark) sp.set('remark', params.remark)
  if (params.createdFrom) sp.set('createdFrom', params.createdFrom)
  if (params.createdTo) sp.set('createdTo', params.createdTo)
}

export async function listWorkHours(params: WorkHourListParams) {
  const { data } = await http.get<{
    content?: WorkHourEntry[]
    records?: WorkHourEntry[]
    total?: number
  }>('/api/work-hours', { params })
  return data
}

export async function createWorkHour(body: {
  taskId: number
  hours: number
  remark?: string
  isRework?: boolean
}) {
  const { data } = await http.post<WorkHourEntry>('/api/work-hours', body)
  return data
}

export async function updateWorkHour(id: number, body: { remark?: string | null }) {
  const { data } = await http.put<WorkHourEntry>(`/api/work-hours/${id}`, body)
  return data
}

export async function downloadWorkHoursExport(
  params: { mode: 'full' | 'simple' } & WorkHourListParams
): Promise<void> {
  const base = import.meta.env.VITE_API_BASE as string
  const sp = new URLSearchParams()
  sp.set('mode', params.mode)
  appendWorkHourQuery(sp, params)
  const url = `${String(base).replace(/\/$/, '')}/api/work-hours/export?${sp.toString()}`
  const token = getToken()
  const res = await fetch(url, {
    headers: token ? { Authorization: `Bearer ${token}` } : {},
  })
  if (!res.ok) {
    throw new Error('导出失败')
  }
  const blob = await res.blob()
  const objectUrl = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = objectUrl
  a.download = params.mode === 'full' ? '工时记录导出-完整版.xlsx' : '工时记录导出-简版.xlsx'
  a.rel = 'noopener'
  a.click()
  URL.revokeObjectURL(objectUrl)
}
