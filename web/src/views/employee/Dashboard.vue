<script setup lang="ts">
import { onMounted, ref } from 'vue'
import * as tasksApi from '@/api/tasks'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const myTasks = ref(0)
const loading = ref(false)

onMounted(async () => {
  if (!auth.user?.id) return
  loading.value = true
  try {
    const data = await tasksApi.listTasks({ page: 1, size: 1, assigneeId: auth.user.id })
    myTasks.value = (data as { total?: number }).total ?? 0
  } catch {
    myTasks.value = 0
  } finally {
    loading.value = false
  }
})
</script>

<template>
  <div class="space-y-6">
    <div class="grid grid-cols-1 md:grid-cols-2 gap-6">
      <div class="wh-card p-6 border-l-4 border-[#10b981]">
        <div class="text-sm text-slate-500">我的待办任务</div>
        <div class="text-3xl font-bold text-[#0f172a] mt-2">{{ loading ? '—' : myTasks }}</div>
        <router-link to="/employee/my-tasks" class="text-sm text-[#3b82f6] mt-4 inline-block hover:underline">
          前往任务列表 →
        </router-link>
      </div>
      <div class="wh-card p-6 border-l-4 border-[#3b82f6]">
        <div class="text-sm text-slate-500">快速操作</div>
        <div class="flex flex-wrap gap-3 mt-4">
          <router-link to="/employee/submit">
            <el-button type="primary">填报工时</el-button>
          </router-link>
          <router-link to="/employee/announcements">
            <el-button>查看公告</el-button>
          </router-link>
        </div>
      </div>
    </div>
    <div class="wh-card p-6">
      <h2 class="text-lg font-semibold text-[#0f172a] mb-2">欢迎回来</h2>
      <p class="text-slate-600 text-sm leading-relaxed">
        这是员工工作台。连接后端后，任务与工时将与此处联动。当前展示基于
        <code class="text-[#3b82f6]">/api/tasks?assigneeId=</code> 的统计。
      </p>
    </div>
  </div>
</template>
