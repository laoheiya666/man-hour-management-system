import http from './http'

export interface TaskTimelineEvent {
  id: number
  eventType: string
  contentHtml?: string | null
  reworkRound?: number | null
  createdAt?: string | null
  attachments?: TaskAttachmentVo[]
}

export interface TaskAttachmentVo {
  id?: number
  fileHash?: string
  objectKey?: string
  originalName?: string
  url?: string
  contentType?: string | null
  fileType?: string
  fileSize?: number
  kind?: string
}

export interface Task {
  id: number
  title: string
  /** 任务行创建时间 */
  createdAt?: string | null
  /** 管理员下发/改派给当前负责人的时间 */
  assignedAt?: string | null
  projectId?: number
  projectName?: string
  status?: string
  assigneeId?: number
  assigneeName?: string
  userId?: number
  priority?: string
  description?: string
  startTime?: string
  endTime?: string
  submitDeadline?: string
  reworkDeadline?: string
  delayCount?: number
  rejectApplyCount?: number
  reworkRound?: number
  /** 员工端：第 N 个分配给本人的任务（按任务 id 递增累计） */
  employeeTaskSeq?: number
  /** 项目标准工时（小时） */
  stdWorkHour?: number | string
  /** 详情接口：项目富文本（Quill HTML） */
  projectContent?: string
  projectNoFilesConfirmed?: boolean
  projectAttachments?: TaskAttachmentVo[]
  taskAttachments?: TaskAttachmentVo[]
  rejectReason?: string
  /** 员工申请延期：待管理员审批时的分钟数；审批后清空 */
  pendingDelayMinutes?: number | null
  /** 员工提交审核时填写的交付说明（HTML） */
  deliveryContent?: string | null
  /** 交付/打回/审核时间线（新数据全量；老数据由前端合并 task 字段） */
  timeline?: TaskTimelineEvent[]
  /** 进行中时未提交的草稿附件（仅详情接口） */
  draftTaskAttachments?: TaskAttachmentVo[]
  updatedAt?: string | null
  /** 管理员打回时指定的「下次审核通过计入工时」（小时），优先于时间推算 */
  pendingLogHours?: number | string | null
}

export async function getTask(id: number) {
  const { data } = await http.get<Task>(`/api/tasks/${id}`)
  return data
}

export async function listTasks(params: {
  page?: number
  size?: number
  projectId?: number
  assigneeId?: number
  status?: string
  keyword?: string
}) {
  const { data } = await http.get<{ content?: Task[]; records?: Task[]; total?: number }>(
    '/api/tasks',
    { params }
  )
  return data
}

/** 员工任务详情：GET /api/tasks/:id（含项目正文与附件） */
export async function getTaskByIdForAssignee(id: number, _assigneeId: number) {
  return getTask(id)
}

export async function markTaskNotificationsRead(taskId: number) {
  await http.post(`/api/notifications/mark-read-for-task/${taskId}`)
}

export async function createTask(body: Record<string, unknown>) {
  const { data } = await http.post<Task>('/api/tasks', body)
  return data
}

export async function updateTask(id: number, body: Partial<Task>) {
  const { data } = await http.put<Task>(`/api/tasks/${id}`, body)
  return data
}

export async function deleteTask(id: number) {
  await http.delete(`/api/tasks/${id}`)
}

export async function withdrawTask(id: number) {
  const { data } = await http.post<Task>(`/api/tasks/${id}/withdraw`, {})
  return data
}

export async function remindTask(id: number) {
  const { data } = await http.post<Task>(`/api/tasks/${id}/remind`, {})
  return data
}

export async function attachTaskAdmin(
  id: number,
  body: { hash: string; fileType: string; originalName: string; size?: number }
) {
  await http.post(`/api/tasks/${id}/attach-admin`, body)
}

export async function acceptTask(id: number) {
  const { data } = await http.post<Task>(`/api/tasks/${id}/accept`)
  return data
}

export async function rejectTask(id: number, reason: string) {
  const { data } = await http.post<Task>(`/api/tasks/${id}/reject`, { reason })
  return data
}

export async function approveRejectTask(id: number, approve: boolean) {
  const { data } = await http.post<Task>(`/api/tasks/${id}/reject/approve`, { approve })
  return data
}

/** 员工一键申请延期（时长由管理员审批时设定） */
export async function delayTask(id: number) {
  const { data } = await http.post<Task>(`/api/tasks/${id}/delay`, {})
  return data
}

export async function approveDelayTask(id: number, approve: boolean, approvedMinutes?: number) {
  const { data } = await http.post<Task>(`/api/tasks/${id}/delay/approve`, {
    approve,
    approvedMinutes: approvedMinutes ?? undefined,
  })
  return data
}

export async function resumeTask(id: number) {
  const { data } = await http.post<Task>(`/api/tasks/${id}/resume`)
  return data
}

export async function attachTask(
  id: number,
  body: { hash: string; fileType: string; originalName: string; size?: number }
) {
  const { data } = await http.post<{ id: number }>(`/api/tasks/${id}/attach`, body)
  return data
}

export async function deleteTaskDraftAttachment(taskId: number, fileId: number) {
  await http.delete(`/api/tasks/${taskId}/files/${fileId}`)
}

export async function submitTask(id: number, deliveryHtml: string) {
  const { data } = await http.post<Task>(`/api/tasks/${id}/submit`, { deliveryHtml: deliveryHtml ?? '' })
  return data
}

export async function reviewApproveTask(id: number) {
  const { data } = await http.post<Task>(`/api/tasks/${id}/review/approve`)
  return data
}

export async function sendBackTask(
  id: number,
  body: { reason: string; reworkDeadline?: string; nextApproveHours?: number | null }
) {
  const { data } = await http.post<Task>(`/api/tasks/${id}/review/send-back`, body)
  return data
}

export async function withdrawTaskSubmission(id: number) {
  const { data } = await http.post<Task>(`/api/tasks/${id}/withdraw-submission`)
  return data
}

export async function remainTask(id: number) {
  const { data } = await http.get<{
    secondsToDeadline?: number | null
    warn15Min?: boolean
  }>(`/api/tasks/${id}/remain`)
  return data
}
