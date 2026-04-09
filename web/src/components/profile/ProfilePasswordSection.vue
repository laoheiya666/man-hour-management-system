<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import * as usersApi from '@/api/users'

const pwdForm = reactive({
  currentPassword: '',
  newPassword: '',
  confirmPassword: '',
})
const pwdSaving = ref(false)

async function submitPasswordChange() {
  if (!pwdForm.currentPassword) {
    ElMessage.warning('请输入当前密码')
    return
  }
  if (!pwdForm.newPassword) {
    ElMessage.warning('请输入新密码')
    return
  }
  if (pwdForm.newPassword.trim() === pwdForm.currentPassword.trim()) {
    ElMessage.warning('新密码不能与当前密码相同')
    return
  }
  if (pwdForm.newPassword !== pwdForm.confirmPassword) {
    ElMessage.warning('两次输入的新密码不一致')
    return
  }
  pwdSaving.value = true
  try {
    await usersApi.updateMyPassword({
      currentPassword: pwdForm.currentPassword,
      newPassword: pwdForm.newPassword,
    })
    pwdForm.currentPassword = ''
    pwdForm.newPassword = ''
    pwdForm.confirmPassword = ''
    ElMessage.success('密码已修改')
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '修改失败')
  } finally {
    pwdSaving.value = false
  }
}
</script>

<template>
  <div class="mb-6 rounded-xl border border-slate-200 bg-slate-50/90 p-4 space-y-4">
    <div class="text-sm font-medium text-[#0f172a]">修改密码</div>
    <el-form label-position="top" class="max-w-md" @submit.prevent="submitPasswordChange">
      <el-form-item label="当前密码">
        <el-input v-model="pwdForm.currentPassword" type="password" show-password autocomplete="current-password" />
      </el-form-item>
      <el-form-item label="新密码">
        <el-input v-model="pwdForm.newPassword" type="password" show-password autocomplete="new-password" />
      </el-form-item>
      <el-form-item label="确认新密码">
        <el-input v-model="pwdForm.confirmPassword" type="password" show-password autocomplete="new-password" />
      </el-form-item>
      <el-button type="primary" :loading="pwdSaving" native-type="submit">保存新密码</el-button>
    </el-form>
  </div>
</template>
