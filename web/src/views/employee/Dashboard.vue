<script setup lang="ts">
import { nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import * as echarts from 'echarts'
import type { ECharts, EChartsOption } from 'echarts'
import * as tasksApi from '@/api/tasks'
import { useAuthStore } from '@/stores/auth'
import {
  DEFAULT_WORKBENCH_PERIOD,
  WORKBENCH_PERIOD_OPTIONS,
  type WorkbenchPeriod,
} from '@/constants/workbenchPeriod'

const auth = useAuthStore()
const loading = ref(false)
const totalTaskCount = ref(0)
const activeTaskCount = ref(0)
const incompleteTaskCount = ref(0)
const completedTaskCount = ref(0)
const failedTaskCount = ref(0)
const workbenchPeriod = ref<WorkbenchPeriod>(DEFAULT_WORKBENCH_PERIOD)
const periodLabel = ref('今日')
const periodHours = ref<number | null>(null)
const periodCompleted = ref(0)
const totalLifeHours = ref<number | null>(null)
const chartMonthLabels = ref<string[]>([])
const chartWorkHours = ref<number[]>([])
const chartCompletedTasks = ref<number[]>([])

const chartEl = ref<HTMLElement | null>(null)
let chart: ECharts | null = null

function buildChartOption(): EChartsOption {
  const labels = chartMonthLabels.value
  const hours = chartWorkHours.value
  const completed = chartCompletedTasks.value
  return {
    textStyle: {
      fontFamily:
        '"Microsoft YaHei", "PingFang SC", "Noto Sans SC", system-ui, -apple-system, sans-serif',
    },
    tooltip: { trigger: 'axis' },
    legend: {
      data: ['入账工时(h)', '完成任务数'],
      top: 12,
      textStyle: { color: '#475569' },
    },
    grid: {
      left: 56,
      right: 52,
      top: 56,
      bottom: 32,
      containLabel: true,
    },
    xAxis: {
      type: 'category',
      data: labels,
      axisLabel: { color: '#64748b', fontSize: 11, rotate: labels.some((l) => l.length > 6) ? 18 : 0 },
      axisLine: { lineStyle: { color: '#cbd5e1' } },
    },
    yAxis: [
      {
        type: 'value',
        name: '工时(h)',
        nameTextStyle: { color: '#64748b', fontSize: 11 },
        splitLine: { lineStyle: { type: 'dashed', color: '#e2e8f0' } },
        axisLabel: { color: '#64748b' },
      },
      {
        type: 'value',
        name: '完成数',
        nameTextStyle: { color: '#64748b', fontSize: 11 },
        splitLine: { show: false },
        minInterval: 1,
        axisLabel: { color: '#64748b' },
      },
    ],
    series: [
      {
        name: '入账工时(h)',
        type: 'bar',
        barMaxWidth: 28,
        data: hours,
        itemStyle: {
          borderRadius: [6, 6, 0, 0],
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: '#34d399' },
            { offset: 1, color: '#10b981' },
          ]),
        },
      },
      {
        name: '完成任务数',
        type: 'line',
        yAxisIndex: 1,
        smooth: true,
        symbolSize: 8,
        data: completed,
        lineStyle: { width: 3, color: '#6366f1' },
        itemStyle: { color: '#6366f1' },
        areaStyle: {
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: 'rgba(99, 102, 241, 0.22)' },
            { offset: 1, color: 'rgba(99, 102, 241, 0.02)' },
          ]),
        },
      },
    ],
  }
}

function renderOrRefreshChart() {
  if (!chartEl.value) return
  if (!chart) {
    chart = echarts.init(chartEl.value)
  }
  chart.setOption(buildChartOption(), true)
}

function onResize() {
  chart?.resize()
}

async function loadDashboard() {
  if (!auth.user?.id) return
  loading.value = true
  try {
    const data = await tasksApi.getEmployeeWorkbench(workbenchPeriod.value)
    totalTaskCount.value = Number(data.totalTaskCount ?? 0)
    activeTaskCount.value = Number(data.activeTaskCount ?? 0)
    incompleteTaskCount.value = Number(data.incompleteTaskCount ?? 0)
    completedTaskCount.value = Number(data.completedTaskCount ?? 0)
    failedTaskCount.value = Number(data.failedTaskCount ?? 0)
    periodLabel.value = data.periodLabel?.trim() || '今日'
    const ph = data.periodSettledWorkHours
    periodHours.value = ph != null && String(ph).trim() !== '' ? Number(ph) : null
    periodCompleted.value = Number(data.periodCompletedTaskCount ?? 0)
    const th = data.totalWorkHours
    totalLifeHours.value = th != null && String(th).trim() !== '' ? Number(th) : null
    chartMonthLabels.value = Array.isArray(data.chartMonthLabels) ? data.chartMonthLabels : []
    chartWorkHours.value = Array.isArray(data.chartWorkHours) ? data.chartWorkHours.map(Number) : []
    chartCompletedTasks.value = Array.isArray(data.chartCompletedTasks) ? data.chartCompletedTasks.map(Number) : []
    await nextTick()
    renderOrRefreshChart()
  } catch {
    totalTaskCount.value = 0
    activeTaskCount.value = 0
    incompleteTaskCount.value = 0
    completedTaskCount.value = 0
    failedTaskCount.value = 0
    periodLabel.value = '今日'
    periodHours.value = null
    periodCompleted.value = 0
    totalLifeHours.value = null
    chartMonthLabels.value = []
    chartWorkHours.value = []
    chartCompletedTasks.value = []
  } finally {
    loading.value = false
  }
}

onMounted(async () => {
  await loadDashboard()
  window.addEventListener('resize', onResize)
})

watch(workbenchPeriod, () => {
  void loadDashboard()
})

onUnmounted(() => {
  window.removeEventListener('resize', onResize)
  chart?.dispose()
  chart = null
})
</script>

<template>
  <div class="space-y-6 employee-dashboard">
    <div class="space-y-4">
      <div>
        <h3 class="text-xs font-semibold text-slate-500 uppercase tracking-wide m-0 mb-2">我的任务结构</h3>
        <div class="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-5 gap-4">
          <div class="wh-card p-5 border-l-4 border-sky-400 bg-gradient-to-br from-white to-sky-50/40 shadow-sm">
            <div class="text-xs font-medium text-slate-500 uppercase tracking-wide">总任务</div>
            <div class="text-2xl font-bold text-[#0f172a] mt-2 tabular-nums">
              {{ loading ? '—' : totalTaskCount }}
            </div>
            <p class="text-[11px] text-slate-500 mt-2 m-0 leading-snug">分配给我的全部状态</p>
          </div>
          <div class="wh-card p-5 border-l-4 border-[#10b981] bg-gradient-to-br from-white to-emerald-50/50 shadow-sm">
            <div class="text-xs font-medium text-slate-500 uppercase tracking-wide">在办任务</div>
            <div class="text-2xl font-bold text-[#0f172a] mt-2 tabular-nums">
              {{ loading ? '—' : activeTaskCount }}
            </div>
            <p class="text-[11px] text-slate-500 mt-2 m-0 leading-snug">待接受·驳回审批·进行中·待审核·已打回</p>
            <router-link to="/employee/my-tasks" class="text-sm text-[#059669] mt-3 inline-block font-medium hover:underline">
              任务列表 →
            </router-link>
          </div>
          <div class="wh-card p-5 border-l-4 border-amber-500 bg-gradient-to-br from-white to-amber-50/50 shadow-sm">
            <div class="text-xs font-medium text-slate-500 uppercase tracking-wide">未完成</div>
            <div class="text-2xl font-bold text-[#0f172a] mt-2 tabular-nums">
              {{ loading ? '—' : incompleteTaskCount }}
            </div>
            <p class="text-[11px] text-slate-500 mt-2 m-0 leading-snug">总任务 − 已完成</p>
          </div>
          <div class="wh-card p-5 border-l-4 border-indigo-500 bg-gradient-to-br from-white to-indigo-50/40 shadow-sm">
            <div class="text-xs font-medium text-slate-500 uppercase tracking-wide">已完成</div>
            <div class="text-2xl font-bold text-[#0f172a] mt-2 tabular-nums">
              {{ loading ? '—' : completedTaskCount }}
            </div>
            <p class="text-[11px] text-slate-500 mt-2 m-0 leading-snug">累计已完成</p>
          </div>
          <div class="wh-card p-5 border-l-4 border-rose-400 bg-gradient-to-br from-white to-rose-50/40 shadow-sm">
            <div class="text-xs font-medium text-slate-500 uppercase tracking-wide">失败任务</div>
            <div class="text-2xl font-bold text-[#0f172a] mt-2 tabular-nums">
              {{ loading ? '—' : failedTaskCount }}
            </div>
            <p class="text-[11px] text-slate-500 mt-2 m-0 leading-snug">已过期 · 已取消</p>
          </div>
        </div>
      </div>
      <div>
        <div class="flex flex-wrap items-center justify-between gap-3 mb-2">
          <h3 class="text-xs font-semibold text-slate-500 uppercase tracking-wide m-0">工时与快捷入口</h3>
          <el-radio-group v-model="workbenchPeriod" size="small">
            <el-radio-button v-for="o in WORKBENCH_PERIOD_OPTIONS" :key="o.value" :label="o.value">
              {{ o.label }}
            </el-radio-button>
          </el-radio-group>
        </div>
        <p class="text-[11px] text-slate-400 m-0 mb-3">
          入账工时按工时记录创建时间汇总；完成任务按状态变为「已完成」的更新时间落入所选窗口。默认「日」为今日实时。
        </p>
        <div class="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-4 gap-4">
          <div class="wh-card p-5 border-l-4 border-[#6366f1] bg-gradient-to-br from-white to-indigo-50/50 shadow-sm">
            <div class="text-xs font-medium text-slate-500 uppercase tracking-wide">
              {{ periodLabel }}入账工时
            </div>
            <div class="text-2xl font-bold text-[#0f172a] mt-2 tabular-nums">
              {{ loading ? '—' : periodHours == null ? '—' : `${periodHours} h` }}
            </div>
            <p class="text-[11px] text-slate-500 mt-2 m-0 leading-snug">按工时记录落库时间汇总</p>
            <router-link to="/employee/work-hour-records" class="text-sm text-indigo-600 mt-3 inline-block font-medium hover:underline">
              查看工时记录 →
            </router-link>
          </div>
          <div class="wh-card p-5 border-l-4 border-[#f59e0b] bg-gradient-to-br from-white to-amber-50/50 shadow-sm">
            <div class="text-xs font-medium text-slate-500 uppercase tracking-wide">{{ periodLabel }}完成任务</div>
            <div class="text-2xl font-bold text-[#0f172a] mt-2 tabular-nums">
              {{ loading ? '—' : periodCompleted }}
            </div>
            <p class="text-[11px] text-slate-500 mt-2 m-0 leading-snug">窗口内标记为已完成</p>
          </div>
          <div class="wh-card p-5 border-l-4 border-[#14b8a6] bg-gradient-to-br from-white to-teal-50/50 shadow-sm">
            <div class="text-xs font-medium text-slate-500 uppercase tracking-wide">累计入账工时</div>
            <div class="text-2xl font-bold text-[#0f172a] mt-2 tabular-nums">
              {{ loading ? '—' : totalLifeHours == null ? '—' : `${totalLifeHours} h` }}
            </div>
            <p class="text-[11px] text-slate-500 mt-2 m-0 leading-snug">历史全部实际工时合计</p>
            <router-link to="/employee/work-hour-records" class="text-sm text-teal-700 mt-3 inline-block font-medium hover:underline">
              工时记录 →
            </router-link>
          </div>
          <div class="wh-card p-5 border-l-4 border-[#3b82f6] bg-gradient-to-br from-white to-sky-50/40 shadow-sm">
            <div class="text-xs font-medium text-slate-500 uppercase tracking-wide">快速操作</div>
            <div class="flex flex-col gap-2 mt-3">
              <router-link to="/employee/work-hour-negotiation">
                <el-button type="primary" class="!w-full">工时协商中心</el-button>
              </router-link>
              <router-link to="/employee/announcements">
                <el-button class="!w-full">查看公告</el-button>
              </router-link>
            </div>
          </div>
        </div>
      </div>
    </div>

    <div
      class="rounded-2xl border border-slate-200/80 bg-gradient-to-b from-slate-50 via-white to-sky-50/30 p-5 shadow-sm overflow-hidden"
    >
      <div class="flex flex-wrap items-center justify-between gap-2 mb-4">
        <div>
          <h2 class="text-base font-semibold text-[#0f172a] m-0 leading-normal">数据看板 · 近 6 个月趋势</h2>
          <p class="text-xs text-slate-500 m-0 mt-1">柱：各月入账工时总和 · 折线：各月完成任务数</p>
        </div>
      </div>
      <div
        ref="chartEl"
        class="employee-dashboard-chart w-full min-h-[320px] rounded-lg border border-slate-100 bg-white"
      />
    </div>

    <div class="wh-card p-5 bg-gradient-to-r from-slate-50 to-white border border-slate-100">
      <h2 class="text-sm font-semibold text-[#0f172a] m-0 mb-1">说明</h2>
      <p class="text-xs text-slate-600 m-0 leading-relaxed">
        统计数据来自
        <code class="text-indigo-600 bg-indigo-50 px-1 rounded">GET /api/tasks/me/workbench?period=DAY|MONTH|…</code>
        ：总任务为分配给您且全部状态之和；未完成 = 总任务 − 已完成；失败 = 已过期 + 已取消；在办为待接受、驳回审批中、进行中、待审核、已打回。入账/完成数可按日·月·季·年·累计切换。
      </p>
    </div>
  </div>
</template>

<style scoped>
.employee-dashboard-chart {
  min-height: 320px;
}
</style>
