<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { FolderOpened, List, UserFilled, Clock } from '@element-plus/icons-vue'
import * as projectsApi from '@/api/projects'
import * as tasksApi from '@/api/tasks'
import * as usersApi from '@/api/users'
import * as workHoursApi from '@/api/workHours'
import AdminChartsPanel from '@/components/admin/AdminChartsPanel.vue'

const route = useRoute()
const router = useRouter()
const stats = ref({ projects: 0, tasks: 0, users: 0, hours: 0 })
const loading = ref(false)
const activeTab = ref('overview')

function syncTabFromRoute() {
  const t = route.query.tab
  activeTab.value = t === 'screen' ? 'screen' : 'overview'
}

watch(
  () => route.query.tab,
  () => syncTabFromRoute()
)

function onTabChange(name: string | number) {
  const tab = String(name)
  const q = { ...route.query } as Record<string, string | string[] | undefined>
  if (tab === 'screen') q.tab = 'screen'
  else delete q.tab
  void router.replace({ path: route.path, query: q })
}

onMounted(async () => {
  syncTabFromRoute()
  loading.value = true
  try {
    const [p, t, u, w] = await Promise.all([
      projectsApi.listProjects({ page: 1, size: 1 }).catch(() => ({})),
      tasksApi.listTasks({ page: 1, size: 1 }).catch(() => ({})),
      usersApi.listUsers({ page: 1, size: 1 }).catch(() => ({})),
      workHoursApi.listWorkHours({ page: 1, size: 1 }).catch(() => ({})),
    ])
    stats.value = {
      projects: (p as { total?: number }).total ?? 0,
      tasks: (t as { total?: number }).total ?? 0,
      users: (u as { total?: number }).total ?? 0,
      hours: (w as { total?: number }).total ?? 0,
    }
  } finally {
    loading.value = false
  }
})
</script>

<template>
  <div class="space-y-4">
    <el-tabs v-model="activeTab" class="dashboard-tabs" @tab-change="onTabChange">
      <el-tab-pane label="控制台概览" name="overview">
        <div class="space-y-6 pt-2">
          <el-row :gutter="16">
            <el-col :xs="24" :sm="12" :lg="6">
              <div class="wh-card p-5 flex items-center gap-4">
                <div class="h-12 w-12 rounded-lg bg-[#3b82f6]/15 flex items-center justify-center text-[#3b82f6]">
                  <el-icon :size="24"><FolderOpened /></el-icon>
                </div>
                <div>
                  <div class="text-sm text-slate-500">项目</div>
                  <div class="text-2xl font-semibold text-[#0f172a]">{{ loading ? '—' : stats.projects }}</div>
                </div>
              </div>
            </el-col>
            <el-col :xs="24" :sm="12" :lg="6">
              <div class="wh-card p-5 flex items-center gap-4">
                <div class="h-12 w-12 rounded-lg bg-[#10b981]/15 flex items-center justify-center text-[#10b981]">
                  <el-icon :size="24"><List /></el-icon>
                </div>
                <div>
                  <div class="text-sm text-slate-500">任务</div>
                  <div class="text-2xl font-semibold text-[#0f172a]">{{ loading ? '—' : stats.tasks }}</div>
                </div>
              </div>
            </el-col>
            <el-col :xs="24" :sm="12" :lg="6">
              <div class="wh-card p-5 flex items-center gap-4">
                <div class="h-12 w-12 rounded-lg bg-[#6366f1]/15 flex items-center justify-center text-[#6366f1]">
                  <el-icon :size="24"><UserFilled /></el-icon>
                </div>
                <div>
                  <div class="text-sm text-slate-500">用户</div>
                  <div class="text-2xl font-semibold text-[#0f172a]">{{ loading ? '—' : stats.users }}</div>
                </div>
              </div>
            </el-col>
            <el-col :xs="24" :sm="12" :lg="6">
              <div class="wh-card p-5 flex items-center gap-4">
                <div class="h-12 w-12 rounded-lg bg-[#f59e0b]/15 flex items-center justify-center text-[#f59e0b]">
                  <el-icon :size="24"><Clock /></el-icon>
                </div>
                <div>
                  <div class="text-sm text-slate-500">工时记录</div>
                  <div class="text-2xl font-semibold text-[#0f172a]">{{ loading ? '—' : stats.hours }}</div>
                </div>
              </div>
            </el-col>
          </el-row>

          <div class="wh-card p-6">
            <h2 class="text-lg font-semibold text-[#0f172a] mb-2">今日概览</h2>
            <p class="text-sm text-slate-500 leading-relaxed">
              连接后端 API 后，此处展示实时汇总。已使用 <code class="text-[#3b82f6]">/api/projects</code>、
              <code class="text-[#3b82f6]">/api/tasks</code>、<code class="text-[#3b82f6]">/api/users</code>、
              <code class="text-[#3b82f6]">/api/work-hours</code>。切换到「可视化大屏」可查看图表化的同一数据源扩展报表。
            </p>
          </div>
        </div>
      </el-tab-pane>
      <el-tab-pane label="数据大屏" name="screen" lazy>
        <div class="pt-2">
          <AdminChartsPanel />
        </div>
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<style scoped>
.dashboard-tabs :deep(.el-tabs__header) {
  margin-bottom: 0;
}
</style>
