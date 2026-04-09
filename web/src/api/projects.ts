import http from './http'

export interface ProjectAttachment {
  id?: number
  objectKey?: string
  fileHash?: string
  hash?: string
  originalName?: string
  url?: string
}

export interface Project {
  id: number
  name: string
  title?: string
  code?: string
  category?: string
  categoryId?: number
  categoryName?: string
  categoryIsOther?: boolean
  noFilesConfirmed?: boolean
  attachmentCount?: number
  hasAttachments?: boolean
  /** 是否已有任务分配到此项目 */
  hasAssignedTask?: boolean
  taskCount?: number
  assignmentStatus?: string
  assignmentLabel?: string
  status?: string
  description?: string
  content?: string
  levelLimit?: number
  /** 后端根据等级档生成的说明文案 */
  levelLimitLabel?: string
  stdWorkHour?: number | string
  /** 项目下最近一次审核通过入账的工时（协商后可能与标准工时不同） */
  lastCompletedWorkHours?: number | string | null
  createdAt?: string
  updatedAt?: string
  attachments?: ProjectAttachment[]
}

export async function listProjects(params: {
  page?: number
  size?: number
  keyword?: string
  categoryId?: number
  levelMin?: number
  levelMax?: number
  createdFrom?: string
  createdTo?: string
  /** 后端白名单：levelLimit | stdWorkHour | createdAt | updatedAt | assignmentStatus */
  sortBy?: string
  /** asc | desc */
  sortOrder?: string
  /** UNASSIGNED | ASSIGNED | ALL；不传则不按分配状态筛选 */
  assignmentStatus?: string
}) {
  const { data } = await http.get<{ content?: Project[]; records?: Project[]; total?: number }>(
    '/api/projects',
    { params }
  )
  return data
}

export async function getProject(id: number) {
  const { data } = await http.get<Project>(`/api/projects/${id}`)
  return data
}

export async function createProject(body: Record<string, unknown>) {
  const { data } = await http.post<Project>('/api/projects', body)
  return data
}

export async function updateProject(id: number, body: Record<string, unknown>) {
  const { data } = await http.put<Project>(`/api/projects/${id}`, body)
  return data
}

export async function deleteProject(id: number) {
  await http.delete(`/api/projects/${id}`)
}
