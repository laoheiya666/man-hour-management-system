<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'

const router = useRouter()
const auth = useAuthStore()
const loading = ref(false)
const form = reactive({
  username: '',
  password: '',
  displayName: '',
})

async function submit() {
  if (!form.username || !form.password) {
    ElMessage.warning('请填写用户名和密码')
    return
  }
  loading.value = true
  try {
    await auth.register({
      username: form.username,
      password: form.password,
      displayName: form.displayName || undefined,
    })
    ElMessage.success('注册成功')
    const r = auth.user?.role === 'ADMIN' ? '/admin/dashboard' : '/employee/dashboard'
    router.replace(r)
  } catch {
    ElMessage.error('注册失败，请稍后重试')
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
          <el-input v-model="form.username" autocomplete="username" size="large" />
        </el-form-item>
        <el-form-item label="密码">
          <el-input v-model="form.password" type="password" show-password size="large" />
        </el-form-item>
        <el-button type="primary" class="w-full !mt-2" size="large" :loading="loading" @click="submit">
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
