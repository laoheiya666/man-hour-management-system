<script setup lang="ts">
import { onActivated, onMounted, onUnmounted, ref, watch, nextTick } from 'vue'
import { ElMessage } from 'element-plus'
import * as echarts from 'echarts'
import * as reportsApi from '@/api/reports'

const lineRef = ref<HTMLDivElement | null>(null)
const pieRef = ref<HTMLDivElement | null>(null)
const barRef = ref<HTMLDivElement | null>(null)
let chartLine: echarts.ECharts | null = null
let chartPie: echarts.ECharts | null = null
let chartBar: echarts.ECharts | null = null
let resizeObserver: ResizeObserver | null = null

const summary = ref<reportsApi.ReportsSummary | null>(null)

async function fetchSummary() {
  try {
    summary.value = await reportsApi.getReportsSummary()
  } catch {
    summary.value = null
    ElMessage.warning('无法加载报表汇总')
  }
}

function applyCharts() {
  const s = summary.value
  const users = s?.userCount ?? 0
  const projects = s?.projectCount ?? 0
  const tasks = s?.taskCount ?? 0
  const done = s?.completedTaskCount ?? 0
  const pending = Math.max(0, tasks - done)

  if (chartLine && lineRef.value) {
    chartLine.setOption({
      color: ['#3b82f6', '#10b981'],
      grid: { left: 48, right: 24, top: 32, bottom: 32 },
      tooltip: { trigger: 'axis' },
      xAxis: {
        type: 'category',
        data: ['用户', '项目', '任务', '已完成'],
        axisLine: { lineStyle: { color: '#cbd5e1' } },
      },
      yAxis: {
        type: 'value',
        splitLine: { lineStyle: { color: '#e2e8f0' } },
      },
      series: [
        {
          name: '数量',
          type: 'line',
          smooth: true,
          data: [users, projects, tasks, done],
          areaStyle: { color: 'rgba(59, 130, 246, 0.12)' },
        },
      ],
    })
  }

  if (chartPie && pieRef.value) {
    chartPie.setOption({
      color: ['#10b981', '#f59e0b'],
      tooltip: { trigger: 'item' },
      series: [
        {
          type: 'pie',
          radius: ['42%', '68%'],
          label: { color: '#475569' },
          data: [
            { value: done, name: '已完成' },
            { value: pending, name: '未完成' },
          ],
        },
      ],
    })
  }

  if (chartBar && barRef.value) {
    chartBar.setOption({
      color: ['#6366f1', '#3b82f6', '#10b981', '#f59e0b'],
      grid: { left: 48, right: 24, top: 24, bottom: 32 },
      tooltip: { trigger: 'axis' },
      xAxis: {
        type: 'category',
        data: ['用户', '项目', '总任务', '已完成'],
        axisLabel: { color: '#64748b' },
      },
      yAxis: { type: 'value', splitLine: { lineStyle: { color: '#e2e8f0' } } },
      series: [{ type: 'bar', data: [users, projects, tasks, done], barWidth: '48%' }],
    })
  }
}

function disposeCharts() {
  chartLine?.dispose()
  chartPie?.dispose()
  chartBar?.dispose()
  chartLine = null
  chartPie = null
  chartBar = null
}

function initOrResizeCharts() {
  disposeCharts()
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
}

/** 等 Tab / flex 布局算出真实宽度后再 init，避免宽度为 0 导致图表挤在一侧 */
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

onMounted(() => {
  window.addEventListener('resize', resize)
  resizeObserver = new ResizeObserver(() => resize())
  void (async () => {
    await bootstrapCharts()
    await fetchSummary()
    applyCharts()
    resize()
    for (const el of [lineRef.value, pieRef.value, barRef.value]) {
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
    <div class="wh-card p-6">
      <h2 class="text-lg font-semibold text-[#0f172a] mb-1">数据大屏</h2>
      <p class="text-sm text-slate-500 mb-6">
        数据来源：<code class="text-xs">GET /api/reports/summary</code>
        <template v-if="summary">
          — 用户 {{ summary.userCount }} / 项目 {{ summary.projectCount }} / 任务 {{ summary.taskCount }} /
          已完成 {{ summary.completedTaskCount }}
        </template>
      </p>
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
      <h3 class="text-base font-semibold text-[#0f172a] mb-4">核心指标对比</h3>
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
