<script setup lang="ts">
import { onActivated, onMounted, onUnmounted, ref, watch, nextTick } from 'vue'
import { ElMessage } from 'element-plus'
import * as echarts from 'echarts'
import type { EChartsOption } from 'echarts'
import * as reportsApi from '@/api/reports'
import * as adminWorkbenchApi from '@/api/adminWorkbench'
import type { WorkbenchStatsPayload } from '@/api/adminWorkbench'
import * as usersApi from '@/api/users'
import type { User } from '@/api/users'
import { normalizePage } from '@/utils/pageData'
import {
  DEFAULT_WORKBENCH_PERIOD,
  WORKBENCH_PERIOD_OPTIONS,
  type WorkbenchPeriod,
} from '@/constants/workbenchPeriod'

const lineRef = ref<HTMLDivElement | null>(null)
const pieRef = ref<HTMLDivElement | null>(null)
const barRef = ref<HTMLDivElement | null>(null)
const workbenchChartRef = ref<HTMLDivElement | null>(null)
let chartLine: echarts.ECharts | null = null
let chartPie: echarts.ECharts | null = null
let chartBar: echarts.ECharts | null = null
let chartWorkbench: echarts.ECharts | null = null
let resizeObserver: ResizeObserver | null = null

const summary = ref<reportsApi.ReportsSummary | null>(null)

const benchLoading = ref(false)
const benchData = ref<WorkbenchStatsPayload | null>(null)
const benchView = ref<'global' | 'self' | 'employee'>('global')
const employeeOptions = ref<User[]>([])
const selectedEmployeeId = ref<number | undefined>(undefined)
/** 入账工时 / 完成数统计窗口，默认今日 */
const workbenchPeriod = ref<WorkbenchPeriod>(DEFAULT_WORKBENCH_PERIOD)

function fmtNum(v: unknown): string {
  if (v == null || v === '') return '—'
  const n = Number(v)
  return Number.isFinite(n) ? String(n) : '—'
}

/** 大屏「指定员工」下拉：展示显示名（与后台用户列表一致），无自定义名时回落登录名 */
function employeeSelectLabel(u: User): string {
  const dn = u.displayName != null ? String(u.displayName).trim() : ''
  const name = dn || u.username
  return `${name} (#${u.id})`
}

/** 与上方「任务结构」卡片同一套字段；null 表示当前视角尚无数据（如未选员工） */
function taskMetricsFromBench(b: WorkbenchStatsPayload | null) {
  if (!b) return null
  return {
    total: Math.max(0, Number(b.totalTaskCount ?? 0)),
    active: Math.max(0, Number(b.activeTaskCount ?? 0)),
    incomplete: Math.max(0, Number(b.incompleteTaskCount ?? 0)),
    completed: Math.max(0, Number(b.completedTaskCount ?? 0)),
    failed: Math.max(0, Number(b.failedTaskCount ?? 0)),
  }
}

function buildWorkbenchChartOption(payload: WorkbenchStatsPayload | null): EChartsOption {
  const labels = payload?.chartMonthLabels ?? []
  const hours = (payload?.chartWorkHours ?? []).map(Number)
  const completed = (payload?.chartCompletedTasks ?? []).map(Number)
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
      axisLabel: { color: '#64748b', fontSize: 11 },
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
        barMaxWidth: 32,
        data: hours,
        itemStyle: {
          borderRadius: [6, 6, 0, 0],
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: '#60a5fa' },
            { offset: 1, color: '#2563eb' },
          ]),
        },
      },
      {
        name: '完成任务数',
        type: 'line',
        yAxisIndex: 1,
        smooth: true,
        symbolSize: 7,
        data: completed,
        lineStyle: { width: 2, color: '#10b981' },
        itemStyle: { color: '#10b981' },
      },
    ],
  }
}

function applyWorkbenchChart() {
  if (!chartWorkbench) return
  chartWorkbench.setOption(buildWorkbenchChartOption(benchData.value), true)
}

function mountWorkbenchChartIfPossible() {
  if (!workbenchChartRef.value) return
  chartWorkbench?.dispose()
  chartWorkbench = echarts.init(workbenchChartRef.value)
  applyWorkbenchChart()
}

async function loadEmployeeOptions() {
  try {
    const data = await usersApi.listUsers({ page: 1, size: 500, role: 'USER' })
    employeeOptions.value = normalizePage<User>(data as never).rows
  } catch {
    employeeOptions.value = []
  }
}

async function loadWorkbench() {
  benchLoading.value = true
  try {
    const p = workbenchPeriod.value
    if (benchView.value === 'global') {
      benchData.value = await adminWorkbenchApi.getAdminWorkbenchGlobal(p)
    } else if (benchView.value === 'self') {
      benchData.value = await adminWorkbenchApi.getAdminWorkbenchMe(p)
    } else if (selectedEmployeeId.value != null) {
      benchData.value = await adminWorkbenchApi.getAdminWorkbenchEmployee(selectedEmployeeId.value, p)
    } else {
      benchData.value = null
    }
    await nextTick()
    mountWorkbenchChartIfPossible()
    chartWorkbench?.resize()
  } catch {
    benchData.value = null
    ElMessage.warning('无法加载工作台统计')
  } finally {
    benchLoading.value = false
  }
}

watch([benchView, selectedEmployeeId, workbenchPeriod], () => {
  if (benchView.value === 'employee' && selectedEmployeeId.value == null) {
    benchData.value = null
    chartWorkbench?.dispose()
    chartWorkbench = null
    return
  }
  void loadWorkbench()
})

async function fetchSummary() {
  try {
    summary.value = await reportsApi.getReportsSummary()
  } catch {
    summary.value = null
    ElMessage.warning('无法加载报表汇总')
  }
}

function applyCharts() {
  const tm = taskMetricsFromBench(benchData.value)
  const taskLabels = ['总任务', '在办', '未完成', '已完成', '失败']
  const taskColors = ['#0ea5e9', '#2563eb', '#f59e0b', '#10b981', '#f43f5e']

  const emptyHint = {
    graphic: {
      type: 'text',
      left: 'center',
      top: 'middle',
      style: {
        text: '请在上文选择统计视角（全员 / 管理员本人 / 指定员工）\n加载任务结构后此处显示图表',
        fill: '#94a3b8',
        fontSize: 13,
        fontFamily: 'Microsoft YaHei, sans-serif',
        textAlign: 'center',
      },
    },
    xAxis: { show: false },
    yAxis: { show: false },
    series: [],
  }

  if (chartLine && lineRef.value) {
    if (!tm) {
      chartLine.setOption(emptyHint, true)
    } else {
      const values = [tm.total, tm.active, tm.incomplete, tm.completed, tm.failed]
      chartLine.setOption(
        {
          graphic: [],
          color: taskColors,
          textStyle: {
            fontFamily:
              '"Microsoft YaHei", "PingFang SC", "Noto Sans SC", system-ui, -apple-system, sans-serif',
          },
          grid: { left: 48, right: 24, top: 40, bottom: 56 },
          tooltip: {
            trigger: 'axis',
            formatter: (params: unknown) => {
              const arr = params as { name: string; value: number }[]
              const row = arr[0]
              if (!row) return ''
              return `${row.name}<br/>数量：${row.value}`
            },
          },
          xAxis: {
            type: 'category',
            data: taskLabels,
            axisLine: { lineStyle: { color: '#cbd5e1' } },
            axisLabel: { color: '#64748b', fontSize: 11, interval: 0, rotate: 24 },
          },
          yAxis: {
            type: 'value',
            minInterval: 1,
            splitLine: { lineStyle: { color: '#e2e8f0' } },
            axisLabel: { color: '#64748b' },
          },
          series: [
            {
              name: '任务指标',
              type: 'line',
              smooth: true,
              symbolSize: 8,
              data: values,
              lineStyle: { width: 2, color: '#3b82f6' },
              itemStyle: { color: '#3b82f6' },
              areaStyle: { color: 'rgba(59, 130, 246, 0.08)' },
            },
          ],
        },
        true,
      )
    }
  }

  if (chartPie && pieRef.value) {
    if (!tm) {
      chartPie.setOption(emptyHint, true)
    } else {
      chartPie.setOption(
        {
          graphic: [],
          color: ['#2563eb', '#10b981', '#f43f5e'],
          textStyle: {
            fontFamily:
              '"Microsoft YaHei", "PingFang SC", "Noto Sans SC", system-ui, -apple-system, sans-serif',
          },
          title: {
            text: String(tm.total),
            subtext: '总任务',
            left: 'center',
            top: '38%',
            textStyle: { fontSize: 22, fontWeight: 'bold', color: '#0f172a' },
            subtextStyle: { fontSize: 12, color: '#64748b' },
          },
          tooltip: {
            trigger: 'item',
            formatter: '{b}: {c} ({d}%)',
          },
          legend: {
            bottom: 8,
            textStyle: { color: '#475569', fontSize: 11 },
            data: ['在办', '已完成', '失败'],
          },
          series: [
            {
              type: 'pie',
              radius: ['44%', '68%'],
              center: ['50%', '46%'],
              avoidLabelOverlap: true,
              label: { color: '#475569', formatter: '{b}\n{c}' },
              data: [
                { value: tm.active, name: '在办' },
                { value: tm.completed, name: '已完成' },
                { value: tm.failed, name: '失败' },
              ],
            },
          ],
        },
        true,
      )
    }
  }

  if (chartBar && barRef.value) {
    if (!tm) {
      chartBar.setOption(emptyHint, true)
    } else {
      const values = [tm.total, tm.active, tm.incomplete, tm.completed, tm.failed]
      chartBar.setOption(
        {
          graphic: [],
          color: taskColors,
          textStyle: {
            fontFamily:
              '"Microsoft YaHei", "PingFang SC", "Noto Sans SC", system-ui, -apple-system, sans-serif',
          },
          grid: { left: 48, right: 24, top: 28, bottom: 56 },
          tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
          xAxis: {
            type: 'category',
            data: taskLabels,
            axisLabel: { color: '#64748b', fontSize: 11, interval: 0, rotate: 20 },
          },
          yAxis: {
            type: 'value',
            minInterval: 1,
            splitLine: { lineStyle: { color: '#e2e8f0' } },
            axisLabel: { color: '#64748b' },
          },
          series: [
            {
              name: '数量',
              type: 'bar',
              data: values.map((v, i) => ({ value: v, itemStyle: { color: taskColors[i] } })),
              barMaxWidth: 36,
            },
          ],
        },
        true,
      )
    }
  }
}

function disposeCharts() {
  chartLine?.dispose()
  chartPie?.dispose()
  chartBar?.dispose()
  chartWorkbench?.dispose()
  chartLine = null
  chartPie = null
  chartBar = null
  chartWorkbench = null
}

function initOrResizeCharts() {
  chartLine?.dispose()
  chartPie?.dispose()
  chartBar?.dispose()
  chartLine = null
  chartPie = null
  chartBar = null
  if (lineRef.value) {
    chartLine = echarts.init(lineRef.value)
  }
  if (pieRef.value) {
    chartPie = echarts.init(pieRef.value)
  }
  if (barRef.value) {
    chartBar = echarts.init(barRef.value)
  }
  applyCharts()
}

function resize() {
  chartLine?.resize()
  chartPie?.resize()
  chartBar?.resize()
  chartWorkbench?.resize()
}

async function bootstrapCharts() {
  await nextTick()
  await new Promise<void>((r) => requestAnimationFrame(() => requestAnimationFrame(() => r())))
  initOrResizeCharts()
  resize()
}

watch(summary, async () => {
  applyCharts()
  await nextTick()
  resize()
})

watch(benchData, async () => {
  applyCharts()
  await nextTick()
  resize()
})

onMounted(() => {
  window.addEventListener('resize', resize)
  resizeObserver = new ResizeObserver(() => resize())
  void (async () => {
    await loadEmployeeOptions()
    await bootstrapCharts()
    await fetchSummary()
    await loadWorkbench()
    applyCharts()
    resize()
    for (const el of [lineRef.value, pieRef.value, barRef.value, workbenchChartRef.value]) {
      if (el) resizeObserver?.observe(el)
    }
  })()
})

onActivated(() => {
  void nextTick(() => resize())
})

onUnmounted(() => {
  window.removeEventListener('resize', resize)
  resizeObserver?.disconnect()
  resizeObserver = null
  disposeCharts()
})
</script>

<template>
  <div class="space-y-6">
    <div class="wh-card p-6 border border-slate-200/80 bg-gradient-to-b from-slate-50/90 via-white to-sky-50/20">
      <div class="flex flex-wrap items-center justify-between gap-3 mb-4">
        <div>
          <h2 class="text-lg font-semibold text-[#0f172a] m-0">工时 · 任务动态大屏</h2>
          <p class="text-xs text-slate-500 m-0 mt-0.5">
            全员汇总与「员工端工作台」同口径指标；可切换查看管理员本人或指定员工。
          </p>
        </div>
        <div class="flex flex-wrap items-center gap-2">
          <el-radio-group v-model="benchView" size="small">
            <el-radio-button label="global">全员</el-radio-button>
            <el-radio-button label="self">管理员本人</el-radio-button>
            <el-radio-button label="employee">指定员工</el-radio-button>
          </el-radio-group>
          <el-select
            v-if="benchView === 'employee'"
            v-model="selectedEmployeeId"
            filterable
            clearable
            placeholder="请选择员工 / 用户"
            class="!w-56"
          >
            <el-option
              v-for="u in employeeOptions"
              :key="u.id"
              :label="employeeSelectLabel(u)"
              :value="u.id"
            />
          </el-select>
        </div>
      </div>

      <div
        v-if="benchView === 'employee' && selectedEmployeeId == null"
        class="text-sm text-amber-700 bg-amber-50 border border-amber-100 rounded-lg px-3 py-2 mb-4"
      >
        请选择一名员工后加载其「在办 / 本月 / 累计」与趋势图。
      </div>

      <div v-else v-loading="benchLoading" class="space-y-4 mb-2">
        <div>
          <h3 class="text-xs font-semibold text-slate-500 uppercase tracking-wide m-0 mb-2">任务结构</h3>
          <div class="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-5 gap-3">
            <div class="rounded-xl border border-slate-200 bg-white/90 p-4 h-full border-t-[3px] border-t-sky-400">
              <div class="text-xs text-slate-500">总任务</div>
              <div class="text-2xl font-bold text-[#0f172a] mt-1 tabular-nums">
                {{ fmtNum(benchData?.totalTaskCount) }}
              </div>
              <p class="text-[11px] text-slate-400 m-0 mt-1">含全部状态</p>
            </div>
            <div class="rounded-xl border border-slate-200 bg-white/90 p-4 h-full border-t-[3px] border-t-blue-500">
              <div class="text-xs text-slate-500">在办任务</div>
              <div class="text-2xl font-bold text-[#0f172a] mt-1 tabular-nums">
                {{ fmtNum(benchData?.activeTaskCount) }}
              </div>
              <p class="text-[11px] text-slate-400 m-0 mt-1">待接受·驳回审批·进行中·待审核·已打回</p>
            </div>
            <div class="rounded-xl border border-slate-200 bg-white/90 p-4 h-full border-t-[3px] border-t-amber-500">
              <div class="text-xs text-slate-500">未完成</div>
              <div class="text-2xl font-bold text-[#0f172a] mt-1 tabular-nums">
                {{ fmtNum(benchData?.incompleteTaskCount) }}
              </div>
              <p class="text-[11px] text-slate-400 m-0 mt-1">总任务 − 已完成</p>
            </div>
            <div class="rounded-xl border border-slate-200 bg-white/90 p-4 h-full border-t-[3px] border-t-emerald-500">
              <div class="text-xs text-slate-500">已完成</div>
              <div class="text-2xl font-bold text-[#0f172a] mt-1 tabular-nums">
                {{ fmtNum(benchData?.completedTaskCount) }}
              </div>
              <p class="text-[11px] text-slate-400 m-0 mt-1">累计状态为已完成</p>
            </div>
            <div class="rounded-xl border border-slate-200 bg-white/90 p-4 h-full border-t-[3px] border-t-rose-400">
              <div class="text-xs text-slate-500">失败任务</div>
              <div class="text-2xl font-bold text-[#0f172a] mt-1 tabular-nums">
                {{ fmtNum(benchData?.failedTaskCount) }}
              </div>
              <p class="text-[11px] text-slate-400 m-0 mt-1">已过期 · 已取消</p>
            </div>
          </div>
        </div>
        <div>
          <div class="flex flex-wrap items-center justify-between gap-3 mb-2">
            <h3 class="text-xs font-semibold text-slate-500 uppercase tracking-wide m-0">工时概览</h3>
            <el-radio-group v-model="workbenchPeriod" size="small">
              <el-radio-button v-for="o in WORKBENCH_PERIOD_OPTIONS" :key="o.value" :label="o.value">
                {{ o.label }}
              </el-radio-button>
            </el-radio-group>
          </div>
          <p class="text-[11px] text-slate-400 m-0 mb-2">
            窗口内入账工时按 work_log 落库时间；完成任务数按状态变为「已完成」的更新时间落入窗口统计。
            默认「日」= 今日实时。
          </p>
          <div class="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <div class="rounded-xl border border-slate-200 bg-white/90 p-4 h-full">
              <div class="text-xs text-slate-500">
                {{ benchData?.periodLabel ?? '今日' }}入账工时
              </div>
              <div class="text-2xl font-bold text-[#0f172a] mt-1 tabular-nums">
                {{ benchData?.periodSettledWorkHours != null ? `${benchData.periodSettledWorkHours} h` : '—' }}
              </div>
              <p class="text-[11px] text-slate-400 m-0 mt-1">按工时记录创建时间</p>
            </div>
            <div class="rounded-xl border border-slate-200 bg-white/90 p-4 h-full">
              <div class="text-xs text-slate-500">{{ benchData?.periodLabel ?? '今日' }}完成任务</div>
              <div class="text-2xl font-bold text-[#0f172a] mt-1 tabular-nums">
                {{ fmtNum(benchData?.periodCompletedTaskCount) }}
              </div>
              <p class="text-[11px] text-slate-400 m-0 mt-1">窗口内标记完成</p>
            </div>
            <div class="rounded-xl border border-slate-200 bg-white/90 p-4 h-full">
              <div class="text-xs text-slate-500">累计入账工时</div>
              <div class="text-2xl font-bold text-[#0f172a] mt-1 tabular-nums">
                {{ benchData?.totalWorkHours != null ? `${benchData.totalWorkHours} h` : '—' }}
              </div>
              <p class="text-[11px] text-slate-400 m-0 mt-1">历史 work_logs 合计</p>
            </div>
          </div>
        </div>
      </div>

      <div
        v-if="benchView !== 'employee' || selectedEmployeeId != null"
        class="workbench-trend-wrap mt-6 border-t border-slate-200/80 pt-5"
      >
        <h3 class="text-sm font-semibold text-[#0f172a] m-0 mb-4 leading-normal">
          近 6 个月：工时与完成数
        </h3>
        <div
          ref="workbenchChartRef"
          class="chart-container h-80 min-h-80 w-full min-w-0 rounded-lg bg-white border border-slate-100 shadow-sm"
        />
      </div>
    </div>

    <div class="wh-card p-6">
      <h2 class="text-lg font-semibold text-[#0f172a] mb-1">数据大屏</h2>
      <p class="text-sm text-slate-500 mb-2 leading-relaxed">
        任务五维（<strong class="font-medium text-slate-600">总任务 · 在办 · 未完成 · 已完成 · 失败</strong>）与上方「任务结构」同一数据源，随「全员 / 管理员本人 / 指定员工」切换而变化。
        饼图按在办、已完成、失败三部分占比（三者之和为总任务）；折线与柱图为全部五项便于对比。
      </p>
      <p v-if="summary" class="text-xs text-slate-400 mb-6 m-0">
        全站资源参考：<code class="text-[11px]">GET /api/reports/summary</code>
        — 用户 {{ summary.userCount }} / 项目 {{ summary.projectCount }} / 任务 {{ summary.taskCount }}（全库） /
        已完成 {{ summary.completedTaskCount }}（全库）
      </p>
      <p v-else class="text-xs text-slate-400 mb-6 m-0">报表汇总加载中或未就绪。</p>
      <el-row :gutter="16">
        <el-col :xs="24" :lg="16">
          <div ref="lineRef" class="chart-container h-80 min-h-80 w-full min-w-0 rounded-lg bg-white" />
        </el-col>
        <el-col :xs="24" :lg="8">
          <div ref="pieRef" class="chart-container h-80 min-h-80 w-full min-w-0 rounded-lg bg-white" />
        </el-col>
      </el-row>
    </div>
    <div class="wh-card p-6">
      <h3 class="text-base font-semibold text-[#0f172a] mb-1">核心指标对比</h3>
      <p class="text-xs text-slate-500 m-0 mb-4">
        同一视角下五项任务指标柱形对比：总任务、在办、未完成（总任务 − 已完成）、已完成、失败（过期 + 取消）。
      </p>
      <div ref="barRef" class="chart-container h-72 min-h-72 w-full min-w-0 rounded-lg bg-white" />
    </div>
  </div>
</template>

<style scoped>
.chart-container {
  position: relative;
  overflow: hidden;
}
</style>
