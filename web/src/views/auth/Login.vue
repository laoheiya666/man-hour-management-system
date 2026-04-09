<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { useNotificationStore } from '@/stores/notification'
import { unlockNotificationSoundFromUserGesture } from '@/utils/notificationSound'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const notificationStore = useNotificationStore()

const loading = ref(false)
const form = reactive({
  username: '',
  password: '',
})

async function submit() {
  if (!form.username || !form.password) {
    ElMessage.warning('请输入用户名和密码')
    return
  }
  unlockNotificationSoundFromUserGesture()
  loading.value = true
  try {
    await auth.login(form.username, form.password)
    await notificationStore.refreshUnreadCount()
    const redirect = (route.query.redirect as string) || ''
    if (redirect && redirect !== '/login') {
      router.replace(redirect)
      return
    }
    const r = auth.user?.role === 'ADMIN' ? '/admin/dashboard' : '/employee/dashboard'
    router.replace(r)
  } catch {
    ElMessage.error('登录失败，请检查账号或后端服务')
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="auth-page min-h-screen flex items-center justify-center px-4 py-12">
    <div class="wh-card w-full max-w-md p-8 md:p-10">
      <div class="text-center mb-8">
        <div class="inline-flex h-12 w-12 items-center justify-center rounded-lg bg-[#0f172a] text-white font-bold mb-3">
          WH
        </div>
        <h1 class="text-2xl font-semibold text-[#0f172a]">工时管理系统</h1>
        <p class="text-sm text-slate-500 mt-1">使用企业账号登录</p>
      </div>
      <el-form label-position="top" @submit.prevent="submit">
        <el-form-item label="用户名">
          <el-input v-model="form.username" autocomplete="username" size="large" placeholder="用户名" />
        </el-form-item>
        <el-form-item label="密码">
          <el-input
            v-model="form.password"
            type="password"
            show-password
            autocomplete="current-password"
            size="large"
            placeholder="密码"
            @keyup.enter="submit"
          />
        </el-form-item>
        <el-button type="primary" class="w-full !mt-2" size="large" :loading="loading" @click="submit">
          登录
        </el-button>
      </el-form>
      <div class="text-center mt-6 text-sm text-slate-500">
        没有账号？
        <router-link to="/register" class="text-[#3b82f6] font-medium hover:underline">注册</router-link>
      </div>
    </div>
  </div>
</template>

<style scoped lang="scss">
.auth-page {
  background: radial-gradient(1200px 600px at 10% -10%, rgb(59 130 246 / 0.15), transparent),
    radial-gradient(800px 400px at 100% 0%, rgb(16 185 129 / 0.12), transparent), var(--wh-brand-bg);
}
</style>
