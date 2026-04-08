import http from './http'

export interface OperationLogRow {
  id: number
  userId?: number
  username?: string
  action?: string
  detail?: string
  ip?: string
  createdAt?: string
}

export async function listOperationLogs(params: { page?: number; size?: number; keyword?: string }) {
  const { data } = await http.get<{
    content?: OperationLogRow[]
    records?: OperationLogRow[]
    total?: number
  }>('/api/operation-logs', { params })
  return data
}
