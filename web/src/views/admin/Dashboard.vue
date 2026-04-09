<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { FolderOpened, List, UserFilled, Clock } from '@element-plus/icons-vue'
import * as projectsApi from '@/api/projects'
import * as tasksApi from '@/api/tasks'
import * as usersApi from '@/api/users'
import * as workHoursApi from '@/api/workHours'
import AdminChartsPanel from '@/components/admin/AdminChartsPanel.vue'
import * as adminWorkbenchApi from '@/api/adminWorkbench'
import type { WorkbenchStatsPayload } from '@/api/adminWorkbench'
import {
  DEFAULT_WORKBENCH_PERIOD,
  WORKBENCH_PERIOD_OPTIONS,
  type WorkbenchPeriod,
} from '@/constants/workbenchPeriod'

const route = useRoute()
const router = useRouter()
const stats = ref({ projects: 0, tasks: 0, users: 0, hours: 0 })
const loading = ref(false)
const workbenchLoading = ref(false)
const workbench = ref<WorkbenchStatsPayload | null>(null)
/** 控制台「全员工时快照」与 workbench 接口 period 一致，默认今日 */
const workbenchPeriod = ref<WorkbenchPeriod>(DEFAULT_WORKBENCH_PERIOD)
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
  workbenchLoading.value = true
  try {
    const [p, t, u, w, wb] = await Promise.all([
      projectsApi.listProjects({ page: 1, size: 1 }).catch(() => ({})),
      tasksApi.listTasks({ page: 1, size: 1 }).catch(() => ({})),
      usersApi.listUsers({ page: 1, size: 1 }).catch(() => ({})),
      workHoursApi.listWorkHours({ page: 1, size: 1 }).catch(() => ({})),
      adminWorkbenchApi.getAdminWorkbenchGlobal(workbenchPeriod.value).catch(() => null),
    ])
    stats.value = {
      projects: (p as { total?: number }).total ?? 0,
      tasks: (t as { total?: number }).total ?? 0,
      users: (u as { total?: number }).total ?? 0,
      hours: (w as { total?: number }).total ?? 0,
    }
    workbench.value = wb
  } finally {
    loading.value = false
    workbenchLoading.value = false
  }
})

watch(workbenchPeriod, async () => {
  workbenchLoading.value = true
  try {
    workbench.value = await adminWorkbenchApi.getAdminWorkbenchGlobal(workbenchPeriod.value)
  } catch {
    workbench.value = null
  } finally {
    workbenchLoading.value = false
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

          <div v-loading="workbenchLoading" class="wh-card p-5 border border-slate-100 bg-gradient-to-r from-slate-50/80 to-white">
            <div class="flex flex-wrap items-center justify-between gap-2 mb-3">
              <h2 class="text-base font-semibold text-[#0f172a] m-0">任务结构（全员）</h2>
              <span class="text-xs text-slate-400">与「数据大屏」全员口径一致 · <code class="text-[11px]">/api/admin/workbench/global</code></span>
            </div>
            <el-row :gutter="12">
              <el-col :xs="12" :sm="8" :lg="4">
                <div class="rounded-lg bg-white border border-slate-100 px-3 py-2.5">
                  <div class="text-[11px] text-slate-500">总任务</div>
                  <div class="text-lg font-bold text-[#0f172a] tabular-nums">{{ workbench?.totalTaskCount ?? '—' }}</div>
                </div>
              </el-col>
              <el-col :xs="12" :sm="8" :lg="4">
                <div class="rounded-lg bg-white border border-slate-100 px-3 py-2.5">
                  <div class="text-[11px] text-slate-500">在办</div>
                  <div class="text-lg font-bold text-sky-700 tabular-nums">{{ workbench?.activeTaskCount ?? '—' }}</div>
                </div>
              </el-col>
              <el-col :xs="12" :sm="8" :lg="4">
                <div class="rounded-lg bg-white border border-slate-100 px-3 py-2.5">
                  <div class="text-[11px] text-slate-500">未完成</div>
                  <div class="text-lg font-bold text-amber-700 tabular-nums">{{ workbench?.incompleteTaskCount ?? '—' }}</div>
                </div>
              </el-col>
              <el-col :xs="12" :sm="8" :lg="4">
                <div class="rounded-lg bg-white border border-slate-100 px-3 py-2.5">
                  <div class="text-[11px] text-slate-500">已完成</div>
                  <div class="text-lg font-bold text-emerald-700 tabular-nums">{{ workbench?.completedTaskCount ?? '—' }}</div>
                </div>
              </el-col>
              <el-col :xs="12" :sm="8" :lg="4">
                <div class="rounded-lg bg-white border border-slate-100 px-3 py-2.5">
                  <div class="text-[11px] text-slate-500">失败</div>
                  <div class="text-lg font-bold text-rose-700 tabular-nums">{{ workbench?.failedTaskCount ?? '—' }}</div>
                  <div class="text-[10px] text-slate-400 mt-0.5">过期·取消</div>
                </div>
              </el-col>
            </el-row>
          </div>

          <div v-loading="workbenchLoading" class="wh-card p-5 border border-indigo-100/80 bg-gradient-to-r from-indigo-50/40 to-white">
            <div class="flex flex-wrap items-center justify-between gap-3 mb-3">
              <h2 class="text-base font-semibold text-[#0f172a] m-0">全员工时快照</h2>
              <el-radio-group v-model="workbenchPeriod" size="small">
                <el-radio-button v-for="o in WORKBENCH_PERIOD_OPTIONS" :key="o.value" :label="o.value">
                  {{ o.label }}
                </el-radio-button>
              </el-radio-group>
            </div>
            <p class="text-[11px] text-slate-500 m-0 mb-3 leading-relaxed">
              与「数据大屏」全员视角同一接口；默认「日」为今日实时入账工时与完成任务数。切换日/月/季/年/总无需打开大屏。
            </p>
            <el-row :gutter="12">
              <el-col :xs="24" :sm="12">
                <div class="rounded-lg bg-white border border-slate-100 px-4 py-3 h-full">
                  <div class="text-xs text-slate-500">{{ workbench?.periodLabel ?? '今日' }}入账工时（全员）</div>
                  <div class="text-xl font-bold text-indigo-700 tabular-nums mt-1">
                    {{
                      workbench?.periodSettledWorkHours != null ? `${workbench.periodSettledWorkHours} h` : '—'
                    }}
                  </div>
                  <p class="text-[10px] text-slate-400 m-0 mt-1">按工时记录创建时间</p>
                </div>
              </el-col>
              <el-col :xs="24" :sm="12">
                <div class="rounded-lg bg-white border border-slate-100 px-4 py-3 h-full">
                  <div class="text-xs text-slate-500">{{ workbench?.periodLabel ?? '今日' }}完成任务（全员）</div>
                  <div class="text-xl font-bold text-amber-700 tabular-nums mt-1">
                    {{ workbench?.periodCompletedTaskCount ?? '—' }}
                  </div>
                  <p class="text-[10px] text-slate-400 m-0 mt-1">窗口内状态变为已完成</p>
                </div>
              </el-col>
            </el-row>
          </div>

          <div class="wh-card p-6">
            <h2 class="text-lg font-semibold text-[#0f172a] mb-2">今日概览</h2>
            <p class="text-sm text-slate-500 leading-relaxed">
              连接后端 API 后，此处展示实时汇总。已使用 <code class="text-[#3b82f6]">/api/projects</code>、
              <code class="text-[#3b82f6]">/api/tasks</code>、<code class="text-[#3b82f6]">/api/users</code>、
              <code class="text-[#3b82f6]">/api/work-hours</code>。切换到「数据大屏」可查看图表与更多维度。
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
