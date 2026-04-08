/** 与后端 TaskStatus 常量一致 */
export const TASK_STATUS_LABEL: Record<string, string> = {
  PENDING_ACCEPT: '待接受',
  REJECT_PENDING: '驳回审批中',
  IN_PROGRESS: '进行中',
  PENDING_REVIEW: '待审核',
  SENT_BACK: '已打回',
  EXPIRED: '已过期',
  COMPLETED: '已完成',
  CANCELLED: '已取消',
}

/** 与后端 SystemSettingService.DEFAULT_TASK_STATUS_UI_JSON 一致，用于系统设置页「恢复默认」 */
export const DEFAULT_TASK_STATUS_UI = {
  order: [
    'PENDING_ACCEPT',
    'REJECT_PENDING',
    'IN_PROGRESS',
    'PENDING_REVIEW',
    'SENT_BACK',
    'EXPIRED',
    'COMPLETED',
    'CANCELLED',
  ] as const,
  colors: {
    PENDING_ACCEPT: '#f56c6c',
    REJECT_PENDING: '#e6a23c',
    IN_PROGRESS: '#409eff',
    PENDING_REVIEW: '#67c23a',
    SENT_BACK: '#e6a23c',
    EXPIRED: '#a16207',
    COMPLETED: '#67c23a',
    CANCELLED: '#909399',
  } as Record<string, string>,
}

export const DEFAULT_PROJECT_ASSIGNMENT_UI = {
  colors: {
    ASSIGNED: '#409eff',
    UNASSIGNED: '#f56c6c',
  } as Record<string, string>,
}

export function taskStatusLabel(status: string | undefined): string {
  if (!status) return '—'
  return TASK_STATUS_LABEL[status] ?? status
}

export type TaskStatusTagType = 'primary' | 'success' | 'warning' | 'info' | 'danger'
export type TaskStatusTagEffect = 'light' | 'plain' | 'dark'

export type TaskStatusTagBinding = {
  type?: TaskStatusTagType
  effect: TaskStatusTagEffect
  style?: Record<string, string>
}

export function hexToRgba(hex: string, alpha: number): string {
  let h = hex.replace('#', '').trim()
  if (h.length === 3) {
    h = h
      .split('')
      .map((c) => c + c)
      .join('')
  }
  const n = parseInt(h, 16)
  if (Number.isNaN(n)) return `rgba(144, 147, 153, ${alpha})`
  const r = (n >> 16) & 255
  const g = (n >> 8) & 255
  const b = n & 255
  return `rgba(${r},${g},${b},${alpha})`
}

/** 未配置自定义颜色时的内置方案 */
export function taskStatusBuiltinTagProps(status: string | undefined): TaskStatusTagBinding {
  if (!status) return { type: 'info', effect: 'plain' }
  switch (status) {
    case 'PENDING_ACCEPT':
      return { type: 'danger', effect: 'light' }
    case 'REJECT_PENDING':
      return { type: 'warning', effect: 'light' }
    case 'SENT_BACK':
      return { type: 'warning', effect: 'plain' }
    case 'EXPIRED':
      return { type: 'warning', effect: 'dark' }
    case 'IN_PROGRESS':
      return { type: 'primary', effect: 'light' }
    case 'PENDING_REVIEW':
      return { type: 'success', effect: 'light' }
    case 'COMPLETED':
      return { type: 'success', effect: 'plain' }
    case 'CANCELLED':
      return { type: 'info', effect: 'plain' }
    default:
      return { type: 'info', effect: 'plain' }
  }
}

/** 若系统设置中配置了该状态的颜色，则使用描边标签样式 */
export function taskStatusTagProps(
  status: string | undefined,
  ui?: { colors?: Record<string, string> } | null
): TaskStatusTagBinding {
  const hex = status && ui?.colors?.[status]
  if (hex) {
    return {
      effect: 'plain',
      style: {
        borderColor: hex,
        color: hex,
        backgroundColor: hexToRgba(hex, 0.14),
      },
    }
  }
  return taskStatusBuiltinTagProps(status)
}

export function projectAssignmentTagProps(
  assigned: boolean,
  ui?: { colors?: Record<string, string> } | null
): TaskStatusTagBinding {
  if (!assigned) {
    const hex = ui?.colors?.UNASSIGNED ?? DEFAULT_PROJECT_ASSIGNMENT_UI.colors.UNASSIGNED
    return {
      effect: 'plain',
      style: {
        borderColor: hex,
        color: hex,
        backgroundColor: hexToRgba(hex, 0.14),
        fontWeight: '600',
      },
    }
  }
  const key = 'ASSIGNED'
  const hex = ui?.colors?.[key] ?? DEFAULT_PROJECT_ASSIGNMENT_UI.colors.ASSIGNED
  return {
    effect: 'plain',
    style: {
      borderColor: hex,
      color: hex,
      backgroundColor: hexToRgba(hex, 0.14),
    },
  }
}
