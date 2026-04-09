<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Camera } from '@element-plus/icons-vue'
import type { UploadRequestOptions } from 'element-plus'
import { uploadFile } from '@/api/files'
import * as usersApi from '@/api/users'
import { resolveFileUrl } from '@/utils/fileUrl'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const uploading = ref(false)

function avatarDisplayUrl(): string {
  const a = auth.user?.avatar
  if (!a) return ''
  return resolveFileUrl(a)
}

const avatarSrc = computed(() => {
  const s = avatarDisplayUrl()
  return s || undefined
})

async function onHttpRequest(opt: UploadRequestOptions) {
  const raw = opt.file as File
  if (!raw) return
  uploading.value = true
  try {
    const res = await uploadFile(raw)
    // 入库使用相对路径 /api/files/public?k=…，避免写成绝对地址后他机或代理下无法加载头像
    let urlToSave = (res.url && res.url.trim()) || ''
    if (!urlToSave && res.objectKey) {
      urlToSave = `/api/files/public?k=${encodeURIComponent(res.objectKey)}`
    }
    if (!urlToSave) {
      throw new Error('上传未返回访问地址')
    }
    await usersApi.updateMyAvatar(urlToSave)
    await auth.fetchMe()
    ElMessage.success('头像已更新')
    opt.onSuccess?.(res as never)
  } catch (e: unknown) {
    ElMessage.error(e instanceof Error ? e.message : '上传失败')
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    opt.onError?.(e as any)
  } finally {
    uploading.value = false
  }
}
</script>

<template>
  <div class="flex flex-wrap items-center gap-4">
    <el-avatar :size="72" :src="avatarSrc">
      {{ auth.user?.username?.[0] || 'U' }}
    </el-avatar>
    <div class="flex flex-col gap-1">
      <el-upload
        :show-file-list="false"
        :http-request="onHttpRequest"
        :disabled="uploading"
      >
        <el-button type="primary" plain :loading="uploading" :icon="Camera">更换头像</el-button>
      </el-upload>
      <span class="text-xs text-slate-500">可上传任意文件作为头像地址；非图片在头像圆框内可能无法预览。建议方形图片。</span>
    </div>
  </div>
</template>
