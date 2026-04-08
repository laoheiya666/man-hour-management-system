import http from './http'

export interface LoginPayload {
  username: string
  password: string
}

export interface RegisterPayload {
  username: string
  password: string
  displayName?: string
}

export interface AuthResponse {
  token?: string
  accessToken?: string
  user?: { id: number; username: string; role: string; displayName?: string }
}

export async function login(payload: LoginPayload) {
  const { data } = await http.post<AuthResponse>('/api/auth/login', payload)
  return data
}

export async function register(payload: RegisterPayload) {
  const { data } = await http.post<AuthResponse>('/api/auth/register', payload)
  return data
}
