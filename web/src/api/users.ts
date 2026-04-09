import http from './http'

export interface User {
  id: number
  username: string
  role: string
  /** 头像地址（相对或绝对 URL） */
  avatar?: string | null
  displayName?: string
  email?: string
  department?: string
  levelScore?: number
  levelLabel?: string
  createdAt?: string | null
  updatedAt?: string | null
  /** 仅 GET /me：全站默认简版导出列 */
  workHourSimpleExportDefaultKeys?: string[]
  /** 仅 GET /me：个人覆盖，空则用全站默认 */
  workHourSimpleExportPersonalKeys?: string[] | null
  /** 仅员工 GET /me：本人「我的工时」导出是否在 Excel 顶部附带汇总块 */
  workHourExportSummary?: boolean | null
  /** 任务列表「仅看在办」偏好（员工我的任务 / 管理员任务管理，服务端持久化） */
  taskListActiveOnly?: boolean
}

export async function getMe() {
  const { data } = await http.get<User>('/api/users/me')
  return data
}

export interface UserMeStats {
  postsPublished?: number
  postsViewed?: number
  likesReceived?: number
}

export async function getMyStats() {
  const { data } = await http.get<UserMeStats>('/api/users/me/stats')
  return data
}

export async function updateMyAvatar(avatarUrl: string) {
  const { data } = await http.put<User>('/api/users/me/avatar', { avatarUrl })
  return data
}

export async function updateMyPassword(body: { currentPassword: string; newPassword: string }) {
  const { data } = await http.put<User>('/api/users/me/password', body)
  return data
}

/** 个人简版工时导出列（空数组=清除个人配置，改用全站默认） */
export async function updateMyWorkHourExportColumns(columns: string[]) {
  const { data } = await http.put<User>('/api/users/me/work-hour-simple-export-columns', { columns })
  return data
}

/** 员工：设置「我的工时」导出是否在表格上方附带汇总（个人独立，与系统设置无关） */
export async function updateMyWorkHourExportSummary(enabled: boolean) {
  const { data } = await http.put<User>('/api/users/me/work-hour-export-summary', { enabled })
  return data
}

/** 保存任务列表「仅看在办」开关（按用户存库，换设备同步） */
export async function updateMyTaskListActiveOnly(enabled: boolean) {
  const { data } = await http.put<User>('/api/users/me/task-list-active-only', { enabled })
  return data
}

export async function listUsers(params: { page?: number; size?: number; keyword?: string; role?: string }) {
  const { data } = await http.get<{ content?: User[]; records?: User[]; total?: number }>(
    '/api/users',
    { params }
  )
  return data
}

export async function createUser(body: Partial<User> & { password?: string }) {
  const { data } = await http.post<User>('/api/users', body)
  return data
}

export async function updateUser(id: number, body: Partial<User> & { password?: string }) {
  const { data } = await http.put<User>(`/api/users/${id}`, body)
  return data
}

/** 管理员：更新指定用户头像 */
export async function updateUserAvatar(id: number, avatarUrl: string) {
  const { data } = await http.put<User>(`/api/users/${id}/avatar`, { avatarUrl })
  return data
}

export async function deleteUser(id: number) {
  await http.delete(`/api/users/${id}`)
}
