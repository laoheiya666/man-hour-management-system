<script setup lang="ts">
import { ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import * as usersApi from '@/api/users'

const auth = useAuthStore()
const input = ref('')
const saving = ref(false)

watch(
  () => auth.user,
  (u) => {
    input.value = u?.customDisplayName ?? ''
  },
  { immediate: true },
)

async function save() {
  saving.value = true
  try {
    await usersApi.updateMyDisplayName(input.value)
    await auth.fetchMe()
    ElMessage.success('显示名已保存')
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '保存失败')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <div class="mb-6 rounded-xl border border-slate-200 bg-slate-50/90 p-4 space-y-3">
    <div class="text-sm font-medium text-[#0f172a]">显示名</div>
    <p class="text-xs text-slate-500 m-0 leading-relaxed">
      留空则各处显示为登录用户名；最长 128 个字符。显示名与登录名全局不可重复（不可与他人的登录名或显示名相同）。
    </p>
    <el-form label-position="top" class="max-w-md" @submit.prevent="save">
      <el-form-item label="自定义显示名">
        <el-input v-model="input" clearable placeholder="可选" maxlength="128" show-word-limit />
      </el-form-item>
      <el-button type="primary" native-type="submit" :loading="saving">保存</el-button>
    </el-form>
  </div>
</template>
