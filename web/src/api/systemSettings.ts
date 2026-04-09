import http from './http'

/** 与后端 SystemSettingService 约定一致，新增可配置项时在此补充常量 */
export const SYSTEM_SETTING_KEYS = {
  taskDefaultSubmitDeadlineTime: 'task.defaultSubmitDeadlineTime',
  taskStatusUi: 'task.statusUi',
  projectAssignmentUi: 'project.assignmentUi',
  workHourSimpleExportColumns: 'workHour.simpleExportColumns',
  /** 管理端工时导出简版 Excel 是否附带顶部汇总 */
  workHourExportSummary: 'workHour.exportSummary',
  /** 管理端工时导出完整版 Excel 是否附带顶部汇总 */
  workHourExportSummaryFull: 'workHour.exportSummaryFull',
  /** 论坛评论输入框占位提示（JSON 字符串数组） */
  forumCommentPlaceholders: 'forum.commentPlaceholders',
} as const

/** 与后端 SystemSettingService.WORK_HOUR_EXPORT_ALLOWED_KEYS 一致，用于管理端简版导出勾选 */
export const WORK_HOUR_EXPORT_FIELD_OPTIONS: { key: string; label: string }[] = [
  { key: 'seq', label: '序号' },
  { key: 'taskId', label: '任务ID' },
  { key: 'taskTitle', label: '任务名称' },
  { key: 'projectTitle', label: '项目名称' },
  { key: 'stdWorkHourAssign', label: '初次工时（分配时）' },
  { key: 'negotiationBaselineHours', label: '当前约定工时（协商后）' },
  { key: 'projectSettlementWorkHours', label: '项目最后完成工时（实际结算）' },
  { key: 'projectLastCompletedWorkHours', label: '项目最后完成工时（实际结算）（旧键）' },
  { key: 'projectCreatedAt', label: '项目创建时间' },
  { key: 'taskAssignedAt', label: '任务下发时间' },
  { key: 'assignee', label: '负责人' },
  { key: 'reworkCount', label: '返工次数' },
  { key: 'initialWorkHours', label: '本段入账工时' },
  { key: 'hours', label: '本段入账工时（旧键）' },
  { key: 'remark', label: '备注' },
  { key: 'workDate', label: '记录时间' },
  { key: 'isRework', label: '返工段工时' },
  { key: 'logId', label: '记录ID' },
]

/** 员工「我的工时」简版导出可选列（与个人资料页一致，无全站默认） */
export const EMPLOYEE_WORK_HOUR_EXPORT_FIELD_OPTIONS: { key: string; label: string }[] = [
  { key: 'seq', label: '序列ID' },
  { key: 'taskId', label: '真实任务ID' },
  { key: 'taskTitle', label: '任务标题' },
  { key: 'projectTitle', label: '项目名称' },
  { key: 'stdWorkHourAssign', label: '初次工时（分配时）' },
  { key: 'negotiationBaselineHours', label: '当前约定工时（协商后）' },
  { key: 'projectSettlementWorkHours', label: '项目最后完成工时（实际结算）' },
  { key: 'workDate', label: '日期' },
  { key: 'initialWorkHours', label: '本段入账工时' },
  { key: 'reworkCount', label: '返工次数' },
  { key: 'remark', label: '备注' },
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
