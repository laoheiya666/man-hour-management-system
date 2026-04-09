import http from './http'
import type { WorkbenchPeriod } from '@/constants/workbenchPeriod'

/** 与员工 /api/tasks/me/workbench 及管理员全员接口字段对齐 */
export interface WorkbenchStatsPayload {
  /** 全部状态任务数 */
  totalTaskCount?: number
  /** 在办：待接受、驳回审批中、进行中、待审核、已打回 */
  activeTaskCount?: number
  /** 未完成 = 总任务 − 已完成 */
  incompleteTaskCount?: number
  /** 已完成（累计） */
  completedTaskCount?: number
  /** 失败：已过期、已取消 */
  failedTaskCount?: number
  /** 当前选择的统计窗口：DAY|MONTH|… */
  workbenchPeriod?: string
  /** 如今日、本月、累计 */
  periodLabel?: string
  /** 窗口内入账工时（按 work_log 创建时间） */
  periodSettledWorkHours?: number
  /** 窗口内完成任务数（updated_at 落在窗口内） */
  periodCompletedTaskCount?: number
  monthCompletedTaskCount?: number
  monthSettledWorkHours?: number
  totalWorkHours?: number
  chartMonthLabels?: string[]
  chartWorkHours?: number[]
  chartCompletedTasks?: number[]
}

export async function getAdminWorkbenchGlobal(period: WorkbenchPeriod = 'DAY') {
  const { data } = await http.get<WorkbenchStatsPayload>('/api/admin/workbench/global', {
    params: { period },
  })
  return data
}

export async function getAdminWorkbenchEmployee(userId: number, period: WorkbenchPeriod = 'DAY') {
  const { data } = await http.get<WorkbenchStatsPayload>(`/api/admin/workbench/employee/${userId}`, {
    params: { period },
  })
  return data
}

export async function getAdminWorkbenchMe(period: WorkbenchPeriod = 'DAY') {
  const { data } = await http.get<WorkbenchStatsPayload>('/api/admin/workbench/me', {
    params: { period },
  })
  return data
}
