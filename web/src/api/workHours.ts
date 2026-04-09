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
  /** 任务状态码，与任务列表一致 */
  taskStatus?: string
  projectTitle?: string
  projectCreatedAt?: string
  /** 分配时初次工时：任务 std 快照或项目标准工时 */
  stdWorkHourAssign?: number | string | null
  /** 协商基准/约定工时（与协商逻辑一致） */
  negotiationBaselineHours?: number | string | null
  /** 所属项目「实际结算」入账工时（与后端 batch 计算一致） */
  projectLastCompletedWorkHours?: number | string | null
  projectSettlementWorkHours?: number | string | null
  /** 本条工时记录对应入账小时（本段实际工时，非任务分配时的初次工时） */
  initialWorkHours?: number | string | null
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

/** 从响应头解析后端 Content-Disposition 中的文件名（含 UTF-8 filename*） */
export function filenameFromContentDisposition(header: string | null): string | null {
  if (!header) return null
  const star = header.match(/filename\*=UTF-8''([^;]+)/i)
  if (star) {
    try {
      return decodeURIComponent(star[1].trim())
    } catch {
      return star[1].trim()
    }
  }
  const q = header.match(/filename="([^"]+)"/i)
  if (q) return q[1].trim()
  const plain = header.match(/filename=([^;]+)/i)
  if (plain) return plain[1].trim().replace(/^"|"$/g, '')
  return null
}

export type WorkHourListResponse = {
  content?: WorkHourEntry[]
  records?: WorkHourEntry[]
  total?: number
  /** 当前筛选条件下全部记录的入账工时（本段 actual_hours）合计 */
  filteredSumHours?: number | string | null
  /** 与表格「返工次数」列逐行相加一致（同一任务多条会重复计） */
  filteredSumRework?: number | null
}

export async function listWorkHours(params: WorkHourListParams) {
  const { data } = await http.get<WorkHourListResponse>('/api/work-hours', { params })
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
  const sp = new URLSearchParams()
  sp.set('mode', params.mode)
  appendWorkHourQuery(sp, params)
  const url = `/api/work-hours/export?${sp.toString()}`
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
  const fromHeader = filenameFromContentDisposition(res.headers.get('Content-Disposition'))
  a.download =
    fromHeader ||
    (params.mode === 'full' ? '工时记录导出-完整版.xlsx' : '工时记录导出-简版.xlsx')
  a.rel = 'noopener'
  a.click()
  URL.revokeObjectURL(objectUrl)
}

/** 员工导出本人记录（/api/work-hours/export-my），参数与 listWorkHours 一致 */
export async function downloadMyWorkHoursExport(
  params: { mode: 'full' | 'simple' } & WorkHourListParams
): Promise<void> {
  const sp = new URLSearchParams()
  sp.set('mode', params.mode)
  appendWorkHourQuery(sp, params)
  const url = `/api/work-hours/export-my?${sp.toString()}`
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
  const fromHeader = filenameFromContentDisposition(res.headers.get('Content-Disposition'))
  a.download =
    fromHeader ||
    (params.mode === 'full' ? '我的工时记录-完整版.xlsx' : '我的工时记录-简版.xlsx')
  a.rel = 'noopener'
  a.click()
  URL.revokeObjectURL(objectUrl)
}
