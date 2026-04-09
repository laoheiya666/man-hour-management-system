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

/** 注册前校验用户名是否未被占用（2～64 字符规则与后端一致） */
export async function checkUsernameAvailable(username: string) {
  const { data } = await http.get<{ available: boolean }>('/api/auth/username-available', {
    params: { username },
  })
  return data.available === true
}
