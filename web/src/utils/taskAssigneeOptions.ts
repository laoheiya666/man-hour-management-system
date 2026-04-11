import type { Project } from '@/api/projects'
import type { User } from '@/api/users'

/** 选人、列表展示用：与 GET /api/users 的 displayName 一致（无自定义显示名时为登录名） */
export function userEffectiveLabel(u: Pick<User, 'username' | 'displayName'>): string {
  const dn = u.displayName != null ? String(u.displayName).trim() : ''
  return dn || u.username
}

/** 与后端任务创建校验一致：项目要求的最低等级分 */
export function projectMinLevelScore(p: Project | null | undefined): number {
  return p?.levelLimit ?? 0
}

/** 仅保留分数达标的员工（role 已由调用方限制为 USER 时可再滤一层） */
export function usersEligibleForProject(users: User[], project: Project | null | undefined): User[] {
  const min = projectMinLevelScore(project)
  return users.filter((u) => (u.levelScore ?? 0) >= min)
}

/** 负责人下拉展示：显示名、ID、头衔、等级分 */
export function assigneeSelectLabel(u: User): string {
  const tier = u.levelLabel?.trim() || '—'
  const score = u.levelScore ?? 0
  return `${userEffectiveLabel(u)} (#${u.id}) ｜ 头衔：${tier} ｜ 等级分：${score}`
}
