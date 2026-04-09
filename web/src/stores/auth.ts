import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import * as authApi from '@/api/auth'
import * as usersApi from '@/api/users'
import { setToken, getToken } from '@/utils/token'
import type { User } from '@/api/users'

export type Role = 'ADMIN' | 'USER'

export const useAuthStore = defineStore('auth', () => {
  const token = ref<string | null>(getToken())
  const user = ref<User | null>(null)
  const loading = ref(false)

  const isAuthenticated = computed(() => !!token.value)
  const role = computed(() => (user.value?.role as Role) || null)

  function resolveToken(res: authApi.AuthResponse): string | null {
    return res.token ?? res.accessToken ?? null
  }

  async function login(username: string, password: string) {
    loading.value = true
    try {
      const res = await authApi.login({ username, password })
      const t = resolveToken(res)
      if (t) {
        token.value = t
        setToken(t)
      }
      if (res.user) {
        user.value = {
          id: res.user.id,
          username: res.user.username,
          role: res.user.role,
          displayName: res.user.displayName,
        }
      }
      // 始终拉取 /me，保证头像等字段与数据库一致（登录响应 user 仅含基础字段）
      if (t) {
        await fetchMe()
      }
      return true
    } finally {
      loading.value = false
    }
  }

  async function register(payload: authApi.RegisterPayload) {
    loading.value = true
    try {
      const res = await authApi.register(payload)
      const t = resolveToken(res)
      if (t) {
        token.value = t
        setToken(t)
      }
      if (res.user) {
        user.value = {
          id: res.user.id,
          username: res.user.username,
          role: res.user.role as Role,
          displayName: res.user.displayName,
        }
      }
      if (t) {
        await fetchMe()
      }
      return true
    } finally {
      loading.value = false
    }
  }

  async function fetchMe() {
    if (!token.value) return
    try {
      user.value = await usersApi.getMe()
    } catch {
      clearSession()
    }
  }

  function clearSession() {
    token.value = null
    user.value = null
    setToken(null)
  }

  function hydrateFromStorage() {
    token.value = getToken()
  }

  return {
    token,
    user,
    loading,
    isAuthenticated,
    role,
    login,
    register,
    fetchMe,
    clearSession,
    hydrateFromStorage,
  }
})
