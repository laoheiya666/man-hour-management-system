const KEY = 'wh_access_token'

export function getToken(): string | null {
  return localStorage.getItem(KEY)
}

export function setToken(token: string | null) {
  if (token) localStorage.setItem(KEY, token)
  else localStorage.removeItem(KEY)
}
