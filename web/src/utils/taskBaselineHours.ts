import type { Task } from '@/api/tasks'

/**
 * 调整工时表单默认填入值：若项目已有「实际结算」工时（已完成任务入账汇总）则优先用其作为默认，否则回退协商基线。
 */
export function taskAdjustmentDefaultHours(t: Task | null | undefined): number {
  if (!t) return 0.1
  const ps = t.projectSettlementWorkHours
  if (ps != null && ps !== '') {
    const x = Number(ps)
    if (Number.isFinite(x) && x > 0) return x
  }
  return taskNegotiationBaselineHours(t)
}

/** 与后端 TaskService.resolveNegotiationBaselineHours 一致；优先接口下发的 negotiationBaselineHours */
export function taskNegotiationBaselineHours(t: Task | null | undefined): number {
  if (!t) return 0.1
  const nb = t.negotiationBaselineHours
  if (nb != null && nb !== '') {
    const x = Number(nb)
    if (Number.isFinite(x) && x > 0) return x
  }
  const p = t.pendingLogHours
  if (p != null && p !== '') {
    const n = Number(p)
    if (Number.isFinite(n) && n > 0) return n
  }
  const s = t.stdWorkHour
  if (s != null && s !== '') {
    const n = Number(s)
    if (Number.isFinite(n) && n > 0) return n
  }
  return 0.1
}
