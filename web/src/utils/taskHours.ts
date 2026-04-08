/** 与后端 TaskService.computeHours 一致：有起止则按分钟换算；否则 0.1h */
export function suggestedApproveHoursFromTaskTimes(start?: string | null, end?: string | null): number {
  if (!start || !end) return 0.1
  const a = new Date(start).getTime()
  const b = new Date(end).getTime()
  if (!Number.isFinite(a) || !Number.isFinite(b)) return 0.1
  const minutes = Math.max(0, Math.floor((b - a) / 60000))
  const hours = Math.round((minutes / 60) * 100) / 100
  return Math.max(0.01, hours || 0.1)
}
