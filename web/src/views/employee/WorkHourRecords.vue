<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { useListAutoRefresh } from '@/utils/useListAutoRefresh'
import { RouterLink } from 'vue-router'
import { ElMessage } from 'element-plus'
import * as workHoursApi from '@/api/workHours'
import type { WorkHourEntry } from '@/api/workHours'
import { normalizePage } from '@/utils/pageData'
import { useUiPreferencesStore } from '@/stores/uiPreferences'
import { dateRangeShortcuts, localYmd } from '@/utils/listDateQuery'

const uiPrefs = useUiPreferencesStore()

const FILTER_DEBOUNCE_MS = 400
let filterDebounceTimer: ReturnType<typeof setTimeout> | null = null
function scheduleFilterReload() {
  if (filterDebounceTimer != null) clearTimeout(filterDebounceTimer)
  filterDebounceTimer = setTimeout(() => {
    filterDebounceTimer = null
    page.current = 1
    void load()
  }, FILTER_DEBOUNCE_MS)
}

const loading = ref(false)
const exporting = ref(false)
const rows = ref<WorkHourEntry[]>([])
const total = ref(0)
const page = reactive({ current: 1, size: 20 })

const keyword = ref('')
const taskTitle = ref('')
const projectTitle = ref('')
const dateRange = ref<string[]>([])
/** 按工时记录落库时间（创建日），仅本地日历今日 */
const onlyTodayRecord = ref(false)
const hoursMin = ref<number | undefined>(undefined)
const hoursMax = ref<number | undefined>(undefined)
const reworkRound = ref<number | undefined>(undefined)
const remarkOnly = ref('')
const filteredSumHours = ref<number | string | null>(null)
const filteredSumRework = ref(0)

function formatAggHours(v: number | string | null | undefined): string {
  if (v == null || v === '') return '0'
  const n = typeof v === 'number' ? v : Number(String(v).replace(/,/g, ''))
  if (!Number.isFinite(n)) return '0'
  return Number.isInteger(n) ? String(n) : String(n)
}

const sumLineText = computed(() => {
  return `入账工时合计 ${formatAggHours(filteredSumHours.value)} h · 返工次数合计 ${filteredSumRework.value}`
})

watch(dateRange, (dr) => {
  if (!onlyTodayRecord.value) return
  const t = localYmd()
  if (!dr || dr.length !== 2 || dr[0] !== t || dr[1] !== t) {
    onlyTodayRecord.value = false
  }
})

function onOnlyTodayRecordChange(on: boolean) {
  if (on) {
    const t = localYmd()
    dateRange.value = [t, t]
  } else {
    dateRange.value = []
  }
  /* 由下方 watch 触发防抖查询 */
}

function buildListParams() {
  let from: string | undefined
  let to: string | undefined
  if (onlyTodayRecord.value) {
    const t = localYmd()
    from = t
    to = t
  } else if (dateRange.value && dateRange.value.length === 2) {
    ;[from, to] = dateRange.value
  }
  return {
    page: page.current,
    size: page.size,
    keyword: keyword.value?.trim() || undefined,
    taskTitle: taskTitle.value?.trim() || undefined,
    projectTitle: projectTitle.value?.trim() || undefined,
    createdFrom: from,
    createdTo: to,
    hoursMin: hoursMin.value,
    hoursMax: hoursMax.value,
    reworkRound: reworkRound.value,
    remark: remarkOnly.value?.trim() || undefined,
  }
}

async function load() {
  loading.value = true
  try {
    const data = await workHoursApi.listWorkHours(buildListParams())
    const n = normalizePage<WorkHourEntry>(data as never)
    rows.value = n.rows
    total.value = n.total
    const ext = data as workHoursApi.WorkHourListResponse
    filteredSumHours.value = ext?.filteredSumHours ?? null
    filteredSumRework.value =
      ext?.filteredSumRework != null && Number.isFinite(Number(ext.filteredSumRework))
        ? Number(ext.filteredSumRework)
        : 0
  } catch {
    rows.value = []
    total.value = 0
    filteredSumHours.value = null
    filteredSumRework.value = 0
    ElMessage.warning('无法加载工时记录')
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  uiPrefs.loadFromStorage()
  void load()
})
useListAutoRefresh(() => void load(), 25000)

watch(
  [keyword, taskTitle, projectTitle, remarkOnly, hoursMin, hoursMax, reworkRound, dateRange, onlyTodayRecord],
  () => {
    scheduleFilterReload()
  },
)

onUnmounted(() => {
  if (filterDebounceTimer != null) clearTimeout(filterDebounceTimer)
})

function onPageChange(p: number) {
  page.current = p
  void load()
}

function onSizeChange(s: number) {
  page.size = s
  page.current = 1
  void load()
}

function searchWh() {
  page.current = 1
  void load()
}

async function exportMy(mode: 'full' | 'simple') {
  exporting.value = true
  try {
    const p = buildListParams()
    await workHoursApi.downloadMyWorkHoursExport({
      mode,
      ...p,
      page: undefined,
      size: undefined,
    })
    ElMessage.success('已开始下载')
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '导出失败')
  } finally {
    exporting.value = false
  }
}
</script>

<template>
  <div class="wh-card p-6">
    <div class="flex flex-wrap items-baseline gap-x-3 gap-y-1 mb-2">
      <h2 class="text-lg font-semibold text-[#0f172a] m-0">我的工时记录</h2>
      <span
        class="text-[11px] text-slate-500 leading-snug max-w-[min(520px,100%)]"
        title="基于当前筛选条件，对全部匹配记录（非仅本页）汇总。返工次数与表格列一致，同一任务多条记录时会重复计入该任务的轮次。"
      >
        当前筛选：{{ sumLineText }}
      </span>
    </div>
    <p class="text-xs text-slate-500 m-0 mb-4">
      列表仅展示当前登录账号的工时；数据来自任务审核等环节自动落库的记录。若需与管理员协商变更入账工时（含进行中/待审核/已完成等阶段），请前往
      <RouterLink to="/employee/work-hour-negotiation" class="text-indigo-600 font-medium">工时协商中心</RouterLink>。
      简版导出列、是否显示导出按钮可在
      <RouterLink to="/employee/profile" class="text-indigo-600 font-medium">个人资料</RouterLink>
      中勾选；下方筛选条件变更后约 {{ FILTER_DEBOUNCE_MS / 1000 }}s 自动查询。
    </p>
    <div class="flex flex-wrap gap-2 mb-2 items-end">
      <el-input v-model="keyword" placeholder="备注/综合（含任务ID）" clearable class="!w-48" @keyup.enter="searchWh" />
      <el-input v-model="taskTitle" placeholder="任务标题或ID" clearable class="!w-40" @keyup.enter="searchWh" />
      <el-input v-model="projectTitle" placeholder="项目名称" clearable class="!w-36" @keyup.enter="searchWh" />
      <el-input v-model="remarkOnly" placeholder="备注精确" clearable class="!w-32" @keyup.enter="searchWh" />
      <el-input-number
        v-model="hoursMin"
        placeholder="工时≥"
        :min="0"
        :precision="2"
        :step="0.5"
        controls-position="right"
        class="!w-[120px]"
      />
      <el-input-number
        v-model="hoursMax"
        placeholder="工时≤"
        :min="0"
        :precision="2"
        :step="0.5"
        controls-position="right"
        class="!w-[120px]"
      />
      <el-input-number
        v-model="reworkRound"
        placeholder="返工轮次"
        :min="0"
        :precision="0"
        controls-position="right"
        class="!min-w-[158px] !w-[158px]"
      />
      <div class="wh-daterange-clip">
        <el-date-picker
          v-model="dateRange"
          type="daterange"
          unlink-panels
          range-separator="至"
          start-placeholder="记录起"
          end-placeholder="记录止"
          value-format="YYYY-MM-DD"
          :shortcuts="dateRangeShortcuts"
          class="!w-full"
        />
      </div>
      <div
        class="flex items-center gap-2 h-8 px-2 rounded-lg border border-slate-200 bg-slate-50/80 shrink-0"
        title="按本条工时记录落库时间（创建日），仅本地日历今日"
      >
        <el-switch v-model="onlyTodayRecord" size="small" @change="onOnlyTodayRecordChange" />
        <span class="text-xs text-slate-600 whitespace-nowrap">仅看今日记录</span>
      </div>
      <el-button type="primary" @click="searchWh">立即查询</el-button>
    </div>
    <div v-if="uiPrefs.workHourExportSimpleButtonEnabled || uiPrefs.workHourExportFullButtonEnabled" class="flex flex-wrap gap-2 mb-4 items-center">
      <el-button
        v-if="uiPrefs.workHourExportSimpleButtonEnabled"
        type="success"
        plain
        :loading="exporting"
        @click="exportMy('simple')"
      >
        导出 Excel（简版）
      </el-button>
      <el-button
        v-if="uiPrefs.workHourExportFullButtonEnabled"
        type="success"
        :loading="exporting"
        @click="exportMy('full')"
      >
        导出 Excel（完整版）
      </el-button>
    </div>
    <p v-else class="text-xs text-amber-700 mb-4 m-0">
      已在个人资料中关闭全部导出按钮；需要导出请到
      <RouterLink to="/employee/profile" class="text-indigo-600 font-medium">个人资料</RouterLink>
      重新勾选。
    </p>
    <el-table v-loading="loading" :data="rows" stripe empty-text="暂无工时记录">
      <el-table-column prop="id" label="ID" width="72" />
      <el-table-column label="任务标题" min-width="180">
        <template #default="{ row }">
          <el-tooltip :content="String(row.taskTitle || '—')" placement="top" :show-after="200">
            <div class="truncate min-w-0">{{ row.taskTitle || '—' }}</div>
          </el-tooltip>
          <span class="text-slate-400 text-xs block">任务ID {{ row.taskId }}</span>
        </template>
      </el-table-column>
      <el-table-column label="项目名称" min-width="160">
        <template #default="{ row }">
          <el-tooltip :content="String(row.projectTitle || '—')" placement="top" :show-after="200">
            <div class="truncate min-w-0">{{ row.projectTitle || '—' }}</div>
          </el-tooltip>
          <span v-if="row.projectId != null" class="text-slate-400 text-xs block">项目ID {{ row.projectId }}</span>
        </template>
      </el-table-column>
      <el-table-column
        label="初次工时（分配时）"
        min-width="178"
        header-cell-class-name="wh-th-nowrap"
      >
        <template #default="{ row }">
          {{
            row.stdWorkHourAssign != null && row.stdWorkHourAssign !== ''
              ? row.stdWorkHourAssign
              : '—'
          }}
        </template>
      </el-table-column>
      <el-table-column
        label="项目最后完成工时（实际结算）"
        min-width="220"
        header-cell-class-name="wh-th-nowrap"
      >
        <template #default="{ row }">
          {{
            row.projectSettlementWorkHours != null && row.projectSettlementWorkHours !== ''
              ? row.projectSettlementWorkHours
              : row.projectLastCompletedWorkHours != null && row.projectLastCompletedWorkHours !== ''
                ? row.projectLastCompletedWorkHours
                : '—'
          }}
        </template>
      </el-table-column>
      <el-table-column prop="workDate" label="日期" width="180" />
      <el-table-column label="本段入账工时(h)" min-width="138" header-cell-class-name="wh-th-nowrap">
        <template #default="{ row }">
          {{ row.initialWorkHours != null && row.initialWorkHours !== '' ? row.initialWorkHours : row.hours ?? '—' }}
        </template>
      </el-table-column>
      <el-table-column label="返工次数" width="88">
        <template #default="{ row }">
          {{ row.reworkRound != null ? row.reworkRound : '—' }}
        </template>
      </el-table-column>
      <el-table-column prop="remark" label="备注" min-width="160" show-overflow-tooltip />
    </el-table>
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
:deep(.wh-th-nowrap .cell) {
  white-space: nowrap;
}
</style>
