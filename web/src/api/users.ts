import http from './http'

export interface User {
  id: number
  username: string
  role: string
  displayName?: string
  email?: string
  department?: string
  levelScore?: number
  levelLabel?: string
  createdAt?: string | null
  updatedAt?: string | null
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

export async function deleteUser(id: number) {
  await http.delete(`/api/users/${id}`)
}
