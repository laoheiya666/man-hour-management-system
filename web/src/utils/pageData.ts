/** Normalize Spring Data / MyBatis style page payloads */
export function normalizePage<T>(
  data:
    | {
        content?: T[]
        records?: T[]
        total?: number
        totalElements?: number
      }
    | null
    | undefined
): { rows: T[]; total: number } {
  const rows = data?.content ?? data?.records ?? []
  const total = data?.total ?? data?.totalElements ?? rows.length
  return { rows, total }
}
