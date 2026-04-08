import http from './http'

/** 与后端 SystemSettingService 约定一致，新增可配置项时在此补充常量 */
export const SYSTEM_SETTING_KEYS = {
  taskDefaultSubmitDeadlineTime: 'task.defaultSubmitDeadlineTime',
  taskStatusUi: 'task.statusUi',
  projectAssignmentUi: 'project.assignmentUi',
  workHourSimpleExportColumns: 'workHour.simpleExportColumns',
} as const

/** 与后端 SystemSettingService.WORK_HOUR_EXPORT_ALLOWED_KEYS 一致，用于简版导出勾选 */
export const WORK_HOUR_EXPORT_FIELD_OPTIONS: { key: string; label: string }[] = [
  { key: 'seq', label: '序号' },
  { key: 'taskId', label: '任务ID' },
  { key: 'taskTitle', label: '任务名称' },
  { key: 'projectTitle', label: '项目名称' },
  { key: 'projectCreatedAt', label: '项目创建时间' },
  { key: 'taskAssignedAt', label: '任务下发时间' },
  { key: 'assignee', label: '负责人' },
  { key: 'reworkCount', label: '打回次数' },
  { key: 'hours', label: '工时' },
  { key: 'remark', label: '备注' },
  { key: 'workDate', label: '记录时间' },
  { key: 'isRework', label: '返工段工时' },
  { key: 'logId', label: '记录ID' },
]

export type SystemSettingsMap = Record<string, string>

export async function getSystemSettings(): Promise<SystemSettingsMap> {
  const { data } = await http.get<SystemSettingsMap>('/api/admin/system-settings')
  return data ?? {}
}

export async function saveSystemSettings(patch: SystemSettingsMap): Promise<SystemSettingsMap> {
  const { data } = await http.put<SystemSettingsMap>('/api/admin/system-settings', patch)
  return data ?? {}
}
