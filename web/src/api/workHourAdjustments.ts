import http from './http'

export interface AdjustmentAttachment {
  url: string
  originalName?: string
  objectKey?: string
}

export interface NegotiationThreadItem {
  kind: string
  label?: string
  at?: string
  userId?: number
  userName?: string
  userAvatar?: string | null
  plain?: string | null
  html?: string | null
}

export interface WorkHourAdjustmentRow {
  id: number
  taskId?: number
  /** 任务标题（列表/详情接口附带） */
  taskTitle?: string | null
  userId?: number
  /** 负责该任务的员工（展示名） */
  employeeName?: string | null
  employeeAvatar?: string | null
  createdByName?: string | null
  createdByAvatar?: string | null
  adminApproverName?: string | null
  adminApproverAvatar?: string | null
  /** 协商留言时间线（头像、昵称、时间、正文） */
  negotiationThread?: NegotiationThreadItem[]
  oldHours?: number | string
  newHours?: number | string
  reason?: string
  reasonHtml?: string | null
  attachmentsJson?: string | null
  status?: string
  initiator?: string
  adminApproverId?: number
  createdBy?: number
  createdAt?: string
  respondedAt?: string
  /** 员工拒绝管理员调整时 */
  respondRejectReason?: string | null
  respondRejectReasonHtml?: string | null
  /** 管理员驳回员工申请时 */
  adminDeclineReason?: string | null
  adminDeclineReasonHtml?: string | null
  /** 当前登录用户是否为发起方且可撤回（对方未处理前） */
  canWithdraw?: boolean
}

export function parseAdjustmentAttachments(json?: string | null): AdjustmentAttachment[] {
  if (!json || !json.trim()) return []
  try {
    const a = JSON.parse(json) as unknown
    return Array.isArray(a) ? (a as AdjustmentAttachment[]) : []
  } catch {
    return []
  }
}

export async function getAdjustment(id: number) {
  const { data } = await http.get<WorkHourAdjustmentRow>(`/api/work-hour-adjustments/${id}`)
  return data
}

export async function createAdjustment(body: {
  taskId: number
  newHours: number
  reason?: string
  reasonHtml?: string
  attachmentsJson?: string
}) {
  const { data } = await http.post<WorkHourAdjustmentRow>('/api/work-hour-adjustments', body)
  return data
}

export async function listAdjustmentsAdmin(params: {
  page?: number
  size?: number
  status?: string
  taskId?: number
  userId?: number
  keyword?: string
}) {
  const { data } = await http.get<{
    content?: WorkHourAdjustmentRow[]
    records?: WorkHourAdjustmentRow[]
    total?: number
  }>('/api/work-hour-adjustments', { params })
  return data
}

export async function listPendingAdjustments(params: { page?: number; size?: number }) {
  const { data } = await http.get<{
    content?: WorkHourAdjustmentRow[]
    records?: WorkHourAdjustmentRow[]
    total?: number
  }>('/api/work-hour-adjustments/pending', { params })
  return data
}

export async function respondAdjustment(
  id: number,
  confirm: boolean,
  rejectReason?: string,
  rejectReasonHtml?: string
) {
  const { data } = await http.post<WorkHourAdjustmentRow>(`/api/work-hour-adjustments/${id}/respond`, {
    confirm,
    rejectReason: rejectReason || undefined,
    rejectReasonHtml: rejectReasonHtml || undefined,
  })
  return data
}

export async function createEmployeeAdjustmentRequest(body: {
  taskId: number
  newHours: number
  reason?: string
  reasonHtml?: string
  attachmentsJson?: string
}) {
  const { data } = await http.post<WorkHourAdjustmentRow>('/api/work-hour-adjustments/employee-request', body)
  return data
}

export async function listMyAdjustmentRequests(params: { page?: number; size?: number }) {
  const { data } = await http.get<{
    content?: WorkHourAdjustmentRow[]
    records?: WorkHourAdjustmentRow[]
    total?: number
  }>('/api/work-hour-adjustments/my-requests', { params })
  return data
}

export async function adminReviewEmployeeAdjustment(
  id: number,
  approve: boolean,
  declineReason?: string,
  declineReasonHtml?: string
) {
  const { data } = await http.post<WorkHourAdjustmentRow>(`/api/work-hour-adjustments/${id}/admin-review`, {
    approve,
    declineReason: declineReason || undefined,
    declineReasonHtml: declineReasonHtml || undefined,
  })
  return data
}

export async function withdrawAdjustment(id: number) {
  const { data } = await http.post<WorkHourAdjustmentRow>(`/api/work-hour-adjustments/${id}/withdraw`, {})
  return data
}
