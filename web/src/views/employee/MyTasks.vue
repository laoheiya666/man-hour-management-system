<script setup lang="ts">
import { nextTick, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { useListAutoRefresh } from '@/utils/useListAutoRefresh'
import { RouterLink } from 'vue-router'
import { ElMessage } from 'element-plus'
import * as tasksApi from '@/api/tasks'
import type { Task } from '@/api/tasks'
import * as usersApi from '@/api/users'
import { normalizePage } from '@/utils/pageData'
import { useAuthStore } from '@/stores/auth'
import { useDisplaySettingsStore } from '@/stores/displaySettings'
import { TASK_STATUS_LABEL, taskStatusLabel, taskStatusTagProps } from '@/utils/taskStatus'
import { dateRangeShortcuts, localYmd } from '@/utils/listDateQuery'

const auth = useAuthStore()
const displaySettings = useDisplaySettingsStore()
const loading = ref(false)
const rows = ref<Task[]>([])
const total = ref(0)
const page = reactive({ current: 1, size: 20 })

const filters = reactive({
  keyword: '',
  status: '' as string,
  projectKeyword: '',
  /** 仅看在办：排除已完成/已过期/已取消 */
  activeOnly: false,
})

/** 任务创建日 YYYY-MM-DD 范围；与「仅看今日创建」可切换 */
const createdRange = ref<string[] | null>(null)
const onlyTodayCreated = ref(false)

const sortState = reactive<{ prop: string; order: 'asc' | 'desc' }>({
  prop: 'status',
  order: 'asc',
})

const statusFilterOptions = Object.entries(TASK_STATUS_LABEL).map(([value, label]) => ({ value, label }))

let debounceTimer: ReturnType<typeof setTimeout> | null = null

function fmtStdHour(v: Task['stdWorkHour'] | Task['negotiationBaselineHours']) {
  if (v === undefined || v === null || v === '') return '—'
  return `${v} 小时`
}

function fmtDateTime(s?: string | null) {
  if (!s) return '—'
  return String(s).replace('T', ' ').replace(/\.\d+$/, '').trim()
}

function mapTablePropToSortBy(prop: string): string | undefined {
  if (!prop) return undefined
  if (prop === 'status') return 'status'
  const m: Record<string, string> = {
    title: 'title',
    projectName: 'projectTitle',
    stdWorkHour: 'stdWorkHour',
    id: 'id',
    createdAt: 'createdAt',
  }
  return m[prop] ?? undefined
}

watch(createdRange, (cr) => {
  if (!onlyTodayCreated.value) return
  const t = localYmd()
  if (!cr || cr.length < 2 || cr[0] !== t || cr[1] !== t) {
    onlyTodayCreated.value = false
  }
})

function onOnlyTodayCreatedChange(on: boolean) {
  if (on) {
    const t = localYmd()
    createdRange.value = [t, t]
  } else {
    createdRange.value = null
  }
  /* 与 filters 相同，由 watch 触发防抖查询 */
}

async function load(silent = false) {
  if (!silent) loading.value = true
  try {
    const apiSort = mapTablePropToSortBy(sortState.prop)
    const tday = localYmd()
    let cf: string | undefined
    let ct: string | undefined
    if (onlyTodayCreated.value) {
      cf = tday
      ct = tday
    } else {
      const cr = createdRange.value
      cf = cr?.[0]
      ct = cr?.[1]
    }
    const data = await tasksApi.listTasks({
      page: page.current,
      size: page.size,
      assigneeId: auth.user?.id,
      keyword: filters.keyword.trim() || undefined,
      status: filters.activeOnly ? undefined : filters.status || undefined,
      projectKeyword: filters.projectKeyword.trim() || undefined,
      activeOnly: filters.activeOnly || undefined,
      createdFrom: cf,
      createdTo: ct,
      sortBy: apiSort,
      sortOrder: apiSort ? sortState.order : undefined,
    })
    const n = normalizePage<Task>(data as never)
    rows.value = n.rows
    total.value = n.total
  } catch {
    if (!silent) {
      rows.value = []
      total.value = 0
      ElMessage.warning('无法加载我的任务')
    }
  } finally {
    if (!silent) loading.value = false
  }
}

function onRealtimeMyTasksRefresh() {
  void load(true)
}

function scheduleAutoSearch() {
  if (debounceTimer) clearTimeout(debounceTimer)
  debounceTimer = setTimeout(() => {
    debounceTimer = null
    page.current = 1
    void load()
  }, 420)
}

function searchNow() {
  if (debounceTimer) {
    clearTimeout(debounceTimer)
    debounceTimer = null
  }
  page.current = 1
  void load()
}

watch(
  () => [filters.keyword, filters.status, filters.projectKeyword, filters.activeOnly, createdRange.value, onlyTodayCreated.value],
  () => scheduleAutoSearch(),
)

function onSortChange(payload: { prop?: string; order: string | null }) {
  const prop = payload.prop || 'status'
  if (!payload.order) {
    sortState.prop = 'status'
    sortState.order = 'asc'
  } else {
    sortState.prop = prop
    sortState.order = payload.order === 'ascending' ? 'asc' : 'desc'
  }
  page.current = 1
  void load()
}

function onPageChange(p: number) {
  page.current = p
  void load()
}

function onSizeChange(s: number) {
  page.size = s
  page.current = 1
  void load()
}

function rowIndex(index: number) {
  return (page.current - 1) * page.size + index + 1
}

/** 避免从服务端恢复开关时触发写库 */
let syncingTaskListPref = false

async function persistTaskListActiveOnly() {
  if (syncingTaskListPref) return
  try {
    await usersApi.updateMyTaskListActiveOnly(filters.activeOnly)
  } catch {
    ElMessage.warning('保存「仅看在办」偏好失败')
  }
}

onMounted(async () => {
  window.addEventListener('wh-my-tasks-refresh', onRealtimeMyTasksRefresh)
  syncingTaskListPref = true
  try {
    const me = await usersApi.getMe()
    filters.activeOnly = me.taskListActiveOnly === true
  } catch {
    /* 使用默认 false */
  }
  await nextTick()
  syncingTaskListPref = false
  void load()
})
useListAutoRefresh(() => void load(true), 25000)

onUnmounted(() => {
  window.removeEventListener('wh-my-tasks-refresh', onRealtimeMyTasksRefresh)
})
</script>

<template>
  <div class="wh-card p-6">
    <h2 class="text-lg font-semibold text-[#0f172a] mb-2">我的任务</h2>
    <p class="text-xs text-slate-500 mb-4">
      支持按标题关键字、状态、项目名称、任务创建日期筛选；修改条件将短暂延迟后自动查询，也可点击「查询」立即刷新。表头可点击排序；默认按任务状态顺序排列（与系统状态排序配置一致）。「仅看在办」会记入账号，换浏览器或设备后仍自动恢复。任务有变更时会通过实时通道在后台刷新当前列表（保留您的筛选与分页）。
    </p>
    <div class="flex flex-wrap gap-2 mb-4 items-end">
      <el-input
        v-model="filters.keyword"
        placeholder="任务标题或任务ID"
        clearable
        class="!w-44"
        @keyup.enter="searchNow"
      />
      <el-select
        v-model="filters.status"
        placeholder="全部状态"
        clearable
        class="!w-40"
        :disabled="filters.activeOnly"
      >
        <el-option v-for="o in statusFilterOptions" :key="o.value" :label="o.label" :value="o.value" />
      </el-select>
      <div class="flex items-center gap-2 h-8 px-2 rounded-lg border border-slate-200 bg-slate-50/80">
        <el-switch v-model="filters.activeOnly" size="small" @change="persistTaskListActiveOnly" />
        <span class="text-xs text-slate-600 whitespace-nowrap">仅看在办</span>
      </div>
      <el-input
        v-model="filters.projectKeyword"
        placeholder="项目名称"
        clearable
        class="!w-44"
        @keyup.enter="searchNow"
      />
      <el-button type="primary" @click="searchNow">查询</el-button>
    </div>
    <div class="flex flex-wrap gap-2 mb-4 items-center">
      <span class="text-xs text-slate-500 shrink-0">创建时间范围</span>
      <div class="wh-daterange-clip">
        <el-date-picker
          v-model="createdRange"
          type="daterange"
          unlink-panels
          range-separator="至"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          value-format="YYYY-MM-DD"
          :shortcuts="dateRangeShortcuts"
          clearable
          class="!w-full"
          @change="searchNow"
        />
      </div>
      <div
        class="flex items-center gap-2 h-8 px-2 rounded-lg border border-slate-200 bg-slate-50/80"
        title="按任务创建日期，仅保留本地日历今日"
      >
        <el-switch v-model="onlyTodayCreated" size="small" @change="onOnlyTodayCreatedChange" />
        <span class="text-xs text-slate-600 whitespace-nowrap">仅看今日创建</span>
      </div>
    </div>
    <div class="overflow-x-auto rounded-lg border border-slate-200/80">
    <el-table
      v-loading="loading"
      class="my-tasks-table min-w-[1480px]"
      :data="rows"
      stripe
      empty-text="暂无任务"
      :default-sort="{ prop: 'status', order: 'ascending' }"
      @sort-change="onSortChange"
    >
      <el-table-column label="序号" width="72">
        <template #default="{ $index }">{{ rowIndex($index) }}</template>
      </el-table-column>
      <el-table-column prop="id" label="任务ID" width="100" sortable="custom" />
      <el-table-column
        prop="title"
        label="任务标题"
        min-width="220"
        sortable="custom"
        show-overflow-tooltip
      />
      <el-table-column prop="status" label="状态" width="130" sortable="custom">
        <template #default="{ row }">
          <el-tag size="small" v-bind="taskStatusTagProps(row.status, displaySettings.taskStatusUi)">
            {{ taskStatusLabel(row.status) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="projectName" label="项目名称" min-width="140" sortable="custom" show-overflow-tooltip>
        <template #default="{ row }">{{ row.projectName || '—' }}</template>
      </el-table-column>
      <el-table-column prop="stdWorkHour" label="初次工时（分配时）" min-width="200" sortable="custom">
        <template #default="{ row }">{{ fmtStdHour(row.stdWorkHour) }}</template>
      </el-table-column>
      <el-table-column label="当前约定工时（协商后）" min-width="252">
        <template #default="{ row }">{{ fmtStdHour(row.negotiationBaselineHours) }}</template>
      </el-table-column>
      <el-table-column label="项目实际结算工时" min-width="248">
        <template #default="{ row }">{{ fmtStdHour(row.projectSettlementWorkHours) }}</template>
      </el-table-column>
      <el-table-column prop="createdAt" label="创建时间" width="172" sortable="custom">
        <template #default="{ row }">{{ fmtDateTime(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="120" fixed="right">
        <template #default="{ row }">
          <RouterLink
            :to="`/employee/task/${row.id}`"
            class="text-indigo-600 hover:underline text-sm font-medium"
          >
            详情
          </RouterLink>
        </template>
      </el-table-column>
    </el-table>
    </div>
    <div class="flex justify-end mt-4">
      <el-pagination
        background
        layout="total, sizes, prev, pager, next"
        :total="total"
        :page-size="page.size"
        :current-page="page.current"
        :page-sizes="[10, 20, 50, 100]"
        @current-change="onPageChange"
        @size-change="onSizeChange"
      />
    </div>
  </div>
</template>

<style scoped>
/* 表头单行显示；列 min-width 已加大，配合底部横向滚动完整展示 */
.my-tasks-table :deep(.el-table__header-wrapper th > .cell) {
  white-space: nowrap;
}
</style>
