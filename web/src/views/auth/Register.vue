<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import * as authApi from '@/api/auth'
import { unlockNotificationSoundFromUserGesture } from '@/utils/notificationSound'

const router = useRouter()
const auth = useAuthStore()
const loading = ref(false)
const checkingUser = ref(false)
const usernameOk = ref<boolean | null>(null)

const form = reactive({
  username: '',
  password: '',
  password2: '',
  displayName: '',
})

async function checkUsername() {
  const u = form.username.trim()
  usernameOk.value = null
  if (u.length < 2 || u.length > 64) {
    usernameOk.value = false
    return
  }
  checkingUser.value = true
  try {
    usernameOk.value = await authApi.checkUsernameAvailable(u)
  } catch {
    usernameOk.value = null
  } finally {
    checkingUser.value = false
  }
}

async function submit() {
  const u = form.username.trim()
  if (u.length < 2 || u.length > 64) {
    ElMessage.warning('用户名长度应为 2～64 个字符')
    return
  }
  if (!form.password) {
    ElMessage.warning('请填写密码')
    return
  }
  if (form.password !== form.password2) {
    ElMessage.warning('两次输入的密码不一致')
    return
  }
  unlockNotificationSoundFromUserGesture()
  if (usernameOk.value !== true) {
    try {
      const ok = await authApi.checkUsernameAvailable(u)
      if (!ok) {
        ElMessage.warning('该用户名已被占用')
        usernameOk.value = false
        return
      }
      usernameOk.value = true
    } catch {
      ElMessage.warning('无法校验用户名，请稍后重试')
      return
    }
  }
  loading.value = true
  try {
    await auth.register({
      username: u,
      password: form.password,
      displayName: form.displayName?.trim() || undefined,
    })
    ElMessage.success('注册成功')
    const r = auth.user?.role === 'ADMIN' ? '/admin/dashboard' : '/employee/dashboard'
    router.replace(r)
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '注册失败')
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="auth-page min-h-screen flex items-center justify-center px-4 py-12">
    <div class="wh-card w-full max-w-md p-8 md:p-10">
      <div class="text-center mb-8">
        <h1 class="text-2xl font-semibold text-[#0f172a]">创建账号</h1>
        <p class="text-sm text-slate-500 mt-1">简单注册，进入工时系统</p>
      </div>
      <el-form label-position="top" @submit.prevent="submit">
        <el-form-item label="显示名称（可选）">
          <el-input v-model="form.displayName" size="large" placeholder="如：张三" />
        </el-form-item>
        <el-form-item label="用户名">
          <el-input
            v-model="form.username"
            autocomplete="username"
            size="large"
            placeholder="2～64 个字符，全平台不可重复"
            @blur="checkUsername"
          />
          <p v-if="checkingUser" class="text-xs text-slate-500 mt-1 m-0">正在检查用户名…</p>
          <p v-else-if="usernameOk === true" class="text-xs text-emerald-600 mt-1 m-0">该用户名可以使用</p>
          <p v-else-if="usernameOk === false" class="text-xs text-rose-600 mt-1 m-0">
            用户名无效或已被占用
          </p>
        </el-form-item>
        <el-form-item label="密码">
          <el-input v-model="form.password" type="password" show-password size="large" autocomplete="new-password" />
        </el-form-item>
        <el-form-item label="确认密码">
          <el-input
            v-model="form.password2"
            type="password"
            show-password
            size="large"
            autocomplete="new-password"
          />
        </el-form-item>
        <el-button type="primary" class="w-full !mt-2" size="large" :loading="loading" native-type="submit">
          注册
        </el-button>
      </el-form>
      <div class="text-center mt-6 text-sm text-slate-500">
        已有账号？
        <router-link to="/login" class="text-[#3b82f6] font-medium hover:underline">去登录</router-link>
      </div>
    </div>
  </div>
</template>

<style scoped lang="scss">
.auth-page {
  background: radial-gradient(1000px 500px at 80% 10%, rgb(16 185 129 / 0.14), transparent),
    radial-gradient(900px 450px at 0% 100%, rgb(59 130 246 / 0.12), transparent), var(--wh-brand-bg);
}
</style>
