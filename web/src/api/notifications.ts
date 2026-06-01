import http from './http'

export interface AppNotification {
  id: number
  title: string
  content?: string
  read?: boolean
  createdAt?: string
  type?: string
  refId?: number
}

/** 与后端 NotificationService.TASK_REF_NOTIFICATION_TYPES 一致，用于跳转任务与隐藏「标为已读」 */
export const TASK_LINK_NOTIFICATION_TYPES = new Set([
  'TASK_ASSIGNED',
  'TASK_UPDATED',
  'TASK_WITHDRAWN',
  'TASK_REMIND',
  'TASK_FILE',
  'TASK_DONE',
  'TASK_BACK',
  'TASK',
  'TASK_DELAY',
  'TASK_EXPIRED',
  'TASK_DEADLINE_SOON',
  'TASK_TERMINATE_REQUEST',
])

export const FORUM_NOTIFICATION_TYPES = new Set(['FORUM_COMMENT', 'FORUM_REPLY', 'FORUM_LIKE'])

/** 与后端 NotificationService.ANNOUNCEMENT 一致 */
export const ANNOUNCEMENT_NOTIFICATION_TYPE = 'ANNOUNCEMENT'

function pathForEmployee(n: AppNotification): string | null {
  if (n.refId == null || !n.type) return null
  if (n.type === ANNOUNCEMENT_NOTIFICATION_TYPE) return `/employee/announcements?id=${n.refId}`
  if (TASK_LINK_NOTIFICATION_TYPES.has(n.type)) return `/employee/task/${n.refId}`
  if (n.type === 'WH_ADJUST') {
    return `/employee/work-hour-negotiation?tab=pending&adjustment=${n.refId}`
  }
  if (n.type === 'WH_ADJUST_DENIED') {
    return `/employee/work-hour-negotiation?tab=mine&adjustment=${n.refId}`
  }
  if (n.type === 'WH_ADJUST_DONE') {
    return `/employee/work-hour-negotiation?tab=mine&adjustment=${n.refId}`
  }
  if (FORUM_NOTIFICATION_TYPES.has(n.type)) return `/employee/forum/post/${n.refId}`
  return null
}

function pathForAdmin(n: AppNotification): string | null {
  if (n.refId == null || !n.type) return null
  if (n.type === 'TASK_DELAY_REQUEST') return `/admin/task/${n.refId}#delay`
  if (n.type === 'TASK_REVIEW') return `/admin/task/${n.refId}#review`
  if (n.type === 'TASK_REJECT') return `/admin/task/${n.refId}#reject`
  if (TASK_LINK_NOTIFICATION_TYPES.has(n.type)) return `/admin/task/${n.refId}`
  if (n.type === 'WH_ADJUST_DONE') {
    return `/admin/work-hours/adjustments?tab=all&adjustment=${n.refId}`
  }
  if (n.type === 'WH_ADJUST_REQUEST') {
    return `/admin/work-hours/adjustments?tab=pendingEmp&adjustment=${n.refId}`
  }
  if (n.type === 'TASK_TERMINATE_RESOLVED') {
    return n.refId != null ? `/admin/task/${n.refId}` : null
  }
  if (FORUM_NOTIFICATION_TYPES.has(n.type)) return `/admin/forum/post/${n.refId}`
  if (n.type === ANNOUNCEMENT_NOTIFICATION_TYPE) return `/admin/announcements/list?id=${n.refId}`
  return null
}

export function employeeNotificationLink(n: AppNotification): string | null {
  return pathForEmployee(n)
}

export function adminNotificationLink(n: AppNotification): string | null {
  return pathForAdmin(n)
}

export function adminLinkLabel(n: AppNotification) {
  if (n.type === 'WH_ADJUST_DONE') return '查看工时调整'
  if (n.type === 'WH_ADJUST_REQUEST') return '审批工时申请'
  if (n.type === 'TASK_REVIEW') return '审核任务'
  if (n.type === 'TASK_REJECT') return '处理驳回'
  if (n.type === 'TASK_DELAY_REQUEST') return '审批延期'
  if (n.type === 'TASK_TERMINATE_RESOLVED') return '查看任务'
  if (n.type === 'TASK_EXPIRED') return '查看任务（已过期）'
  if (n.type === 'TASK_DEADLINE_SOON') return '查看任务'
  if (n.type && TASK_LINK_NOTIFICATION_TYPES.has(n.type)) return '查看任务'
  if (n.type && FORUM_NOTIFICATION_TYPES.has(n.type)) return '前往论坛'
  if (n.type === ANNOUNCEMENT_NOTIFICATION_TYPE) return '前往公告'
  return '前往'
}

/** 解析未读总数：兼容 axios 已解包为 { count }，以及仍带一层 { data: { count } } 的情况 */
function parseUnreadCountPayload(raw: unknown): number {
  if (typeof raw === 'number') return raw
  if (raw && typeof raw === 'object') {
    const o = raw as Record<string, unknown>
    if (typeof o.count === 'number') return o.count
    const inner = o.data
    if (inner && typeof inner === 'object' && typeof (inner as Record<string, unknown>).count === 'number') {
      return (inner as { count: number }).count
    }
  }
  return 0
}

export async function getUnreadCount() {
  const res = await http.get('/api/notifications/unread-count')
  return parseUnreadCountPayload(res.data)
}

export async function listNotifications(params: {
  page?: number
  size?: number
  read?: boolean
  keyword?: string
  tab?: 'task' | 'forum' | 'other'
}) {
  const { data } = await http.get<{
    content?: AppNotification[]
    records?: AppNotification[]
    total?: number
  }>('/api/notifications', { params })
  return data
}

export async function getUnreadCountsByTab() {
  const { data } = await http.get<{ task?: number; forum?: number; other?: number }>(
    '/api/notifications/unread-by-tab'
  )
  return data ?? { task: 0, forum: 0, other: 0 }
}

export async function markRead(id: number) {
  await http.post(`/api/notifications/${id}/read`)
}

export async function deleteNotification(id: number) {
  await http.delete(`/api/notifications/${id}`)
}

/** 当前用户全部通知标为已读，返回更新条数 */
export async function markAllNotificationsRead() {
  const { data } = await http.post<number>('/api/notifications/mark-all-read')
  return typeof data === 'number' ? data : 0
}
