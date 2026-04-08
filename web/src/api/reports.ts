import http from './http'

export interface ReportsSummary {
  userCount?: number
  projectCount?: number
  taskCount?: number
  completedTaskCount?: number
}

export async function getReportsSummary() {
  const { data } = await http.get<ReportsSummary>('/api/reports/summary')
  return data
}
