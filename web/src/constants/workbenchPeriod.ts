/** 与后端 WorkbenchPeriod 一致 */
export type WorkbenchPeriod = 'DAY' | 'MONTH' | 'QUARTER' | 'YEAR' | 'ALL'

export const WORKBENCH_PERIOD_OPTIONS: { value: WorkbenchPeriod; label: string }[] = [
  { value: 'DAY', label: '日' },
  { value: 'MONTH', label: '月' },
  { value: 'QUARTER', label: '季' },
  { value: 'YEAR', label: '年' },
  { value: 'ALL', label: '总' },
]

export const DEFAULT_WORKBENCH_PERIOD: WorkbenchPeriod = 'DAY'
