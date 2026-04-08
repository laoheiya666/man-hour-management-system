<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useAuthStore } from '@/stores/auth'
import * as usersApi from '@/api/users'
import { useUiPreferencesStore } from '@/stores/uiPreferences'

const auth = useAuthStore()
const uiPrefs = useUiPreferencesStore()
const loading = ref(false)
const stats = ref<usersApi.UserMeStats | null>(null)

onMounted(async () => {
  uiPrefs.loadFromStorage()
  loading.value = true
  try {
    await auth.fetchMe()
    stats.value = await usersApi.getMyStats()
  } catch {
    stats.value = null
  } finally {
    loading.value = false
  }
})
</script>

<template>
  <div class="max-w-3xl space-y-6">
    <div class="wh-card p-8">
      <h2 class="text-lg font-semibold text-[#0f172a] mb-6">个人资料</h2>
      <el-skeleton v-if="loading" :rows="6" animated />
      <template v-else>
        <el-descriptions :column="1" border class="!bg-white rounded-lg overflow-hidden mb-6">
          <el-descriptions-item label="用户名">{{ auth.user?.username }}</el-descriptions-item>
          <el-descriptions-item label="显示名">{{ auth.user?.displayName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="角色">
            <el-tag type="success" effect="light">{{ auth.user?.role }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="邮箱">{{ auth.user?.email || '—' }}</el-descriptions-item>
          <el-descriptions-item label="部门">{{ auth.user?.department || '—' }}</el-descriptions-item>
        </el-descriptions>

        <div class="grid grid-cols-1 sm:grid-cols-3 gap-4">
          <div class="rounded-xl border border-slate-200 bg-gradient-to-br from-sky-50 to-white p-4 text-center">
            <div class="text-xs text-slate-500">发布帖子</div>
            <div class="text-2xl font-bold text-[#0f172a] mt-1">{{ stats?.postsPublished ?? 0 }}</div>
          </div>
          <div class="rounded-xl border border-slate-200 bg-gradient-to-br from-violet-50 to-white p-4 text-center">
            <div class="text-xs text-slate-500">浏览过帖子（去重）</div>
            <div class="text-2xl font-bold text-[#0f172a] mt-1">{{ stats?.postsViewed ?? 0 }}</div>
          </div>
          <div class="rounded-xl border border-slate-200 bg-gradient-to-br from-emerald-50 to-white p-4 text-center">
            <div class="text-xs text-slate-500">帖子被点赞</div>
            <div class="text-2xl font-bold text-[#0f172a] mt-1">{{ stats?.likesReceived ?? 0 }}</div>
          </div>
        </div>

        <div class="rounded-xl border border-slate-200 bg-slate-50/90 p-4 mt-6">
          <div class="flex flex-wrap items-center justify-between gap-4">
            <div>
              <div class="text-sm font-medium text-[#0f172a]">通知声音提醒</div>
              <p class="text-xs text-slate-500 mt-1 mb-0">
                默认开启。关闭后，收到新通知时不再播放提示音（仅本浏览器记住）。
              </p>
            </div>
            <el-switch
              :model-value="uiPrefs.notificationSoundEnabled"
              @change="(v: boolean) => uiPrefs.setNotificationSoundEnabled(v)"
            />
          </div>
        </div>
      </template>
      <p class="text-xs text-slate-500 mt-6 mb-0">
        账户来自 <code class="text-[#3b82f6]">GET /api/users/me</code>，论坛统计来自
        <code class="text-[#3b82f6]">GET /api/users/me/stats</code>
      </p>
    </div>
  </div>
</template>
