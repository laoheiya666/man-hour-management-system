import http from './http'

export interface LevelTier {
  id: number
  sortOrder: number
  label: string
  bandMin: number
  bandMax: number
}

export async function listLevelTiersAll() {
  const { data } = await http.get<LevelTier[]>('/api/level-tiers/all')
  return data
}

export async function createLevelTier(body: {
  sortOrder?: number
  label: string
  bandMin: number
  bandMax: number
}) {
  const { data } = await http.post<LevelTier>('/api/level-tiers', body)
  return data
}

export async function updateLevelTier(
  id: number,
  body: { sortOrder?: number; label: string; bandMin: number; bandMax: number }
) {
  const { data } = await http.put<LevelTier>(`/api/level-tiers/${id}`, body)
  return data
}

export async function deleteLevelTier(id: number) {
  await http.delete(`/api/level-tiers/${id}`)
}
