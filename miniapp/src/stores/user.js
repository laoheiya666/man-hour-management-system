import { defineStore } from 'pinia'
import { get, post } from '@/utils/request'

/**
 * 用户状态：登录后写入 token 与 user（含 id、username、role、displayName）。
 * 登录入口：pages/login/login.vue，调用 login() POST /api/auth/login。
 * 若仅手动粘贴 token，请保证本地 user 含 id，或进入首页后会请求 /api/users/me 补全。
 */
export const useUserStore = defineStore('user', {
  state: () => ({
    token: '',
    user: null
  }),
  getters: {
    isLoggedIn: (state) => Boolean(state.token),
    isAdmin: (state) => state.user?.role === 'ADMIN',
    displayName: (state) =>
      state.user?.displayName || state.user?.username || state.user?.name || '员工'
  },
  actions: {
    setToken(token) {
      this.token = token || ''
      try {
        if (token) {
          uni.setStorageSync('token', token)
        } else {
          uni.removeStorageSync('token')
        }
      } catch (_) {}
    },
    setUser(user) {
      this.user = user
      try {
        if (user) {
          uni.setStorageSync('user', JSON.stringify(user))
        } else {
          uni.removeStorageSync('user')
        }
      } catch (_) {}
    },
    restoreFromStorage() {
      try {
        const t = uni.getStorageSync('token')
        if (t) this.token = t
        const u = uni.getStorageSync('user')
        if (u) this.user = typeof u === 'string' ? JSON.parse(u) : u
      } catch (_) {}
    },
    logout() {
      this.token = ''
      this.user = null
      try {
        uni.removeStorageSync('token')
        uni.removeStorageSync('user')
      } catch (_) {}
    },
    async login(username, password) {
      const data = await post('/api/auth/login', { username, password })
      this.setToken(data.token)
      this.setUser(data.user)
      return data
    },
    async fetchMe() {
      const me = await get('/api/users/me')
      this.setUser({ ...(this.user || {}), ...me })
      return me
    }
  }
})
