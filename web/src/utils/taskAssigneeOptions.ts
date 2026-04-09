import type { Project } from '@/api/projects'
import type { User } from '@/api/users'

/** 与后端任务创建校验一致：项目要求的最低等级分 */
export function projectMinLevelScore(p: Project | null | undefined): number {
  return p?.levelLimit ?? 0
}

/** 仅保留分数达标的员工（role 已由调用方限制为 USER 时可再滤一层） */
export function usersEligibleForProject(users: User[], project: Project | null | undefined): User[] {
  const min = projectMinLevelScore(project)
  return users.filter((u) => (u.levelScore ?? 0) >= min)
}

/** 负责人下拉展示：用户名、ID、头衔、等级分 */
export function assigneeSelectLabel(u: User): string {
  const tier = u.levelLabel?.trim() || '—'
  const score = u.levelScore ?? 0
  return `${u.username} (#${u.id}) ｜ 头衔：${tier} ｜ 等级分：${score}`
}
