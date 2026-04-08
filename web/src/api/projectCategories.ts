import http from './http'

export interface ProjectCategory {
  id: number
  name: string
  defaultStdHours?: number | string
  sortOrder?: number
  isOther?: boolean
}

export async function listProjectCategoriesAll() {
  const { data } = await http.get<ProjectCategory[]>('/api/project-categories/all')
  return data
}

export async function listProjectCategories(params: {
  page?: number
  size?: number
  keyword?: string
}) {
  const { data } = await http.get<{
    content?: ProjectCategory[]
    records?: ProjectCategory[]
    total?: number
  }>('/api/project-categories', { params })
  return data
}

export async function createProjectCategory(body: {
  name: string
  defaultStdHours?: number
  sortOrder?: number
  isOther?: boolean
}) {
  const { data } = await http.post<ProjectCategory>('/api/project-categories', body)
  return data
}

export async function updateProjectCategory(
  id: number,
  body: Partial<{ name: string; defaultStdHours: number; sortOrder: number; isOther: boolean }>
) {
  const { data } = await http.put<ProjectCategory>(`/api/project-categories/${id}`, body)
  return data
}

export async function deleteProjectCategory(id: number) {
  await http.delete(`/api/project-categories/${id}`)
}
