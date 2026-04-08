import http from './http'

export interface WorkHourAdjustmentRow {
  id: number
  taskId?: number
  userId?: number
  oldHours?: number | string
  newHours?: number | string
  reason?: string
  status?: string
  initiator?: string
  adminApproverId?: number
  createdAt?: string
}

export async function createAdjustment(body: { taskId: number; newHours: number; reason: string }) {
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

export async function respondAdjustment(id: number, confirm: boolean) {
  const { data } = await http.post<WorkHourAdjustmentRow>(`/api/work-hour-adjustments/${id}/respond`, {
    confirm,
  })
  return data
}

export async function createEmployeeAdjustmentRequest(body: {
  taskId: number
  newHours: number
  reason: string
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

export async function adminReviewEmployeeAdjustment(id: number, approve: boolean, declineReason?: string) {
  const { data } = await http.post<WorkHourAdjustmentRow>(`/api/work-hour-adjustments/${id}/admin-review`, {
    approve,
    declineReason,
  })
  return data
}
