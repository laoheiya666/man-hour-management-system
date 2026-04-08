<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Rank } from '@element-plus/icons-vue'
import {
  SYSTEM_SETTING_KEYS,
  WORK_HOUR_EXPORT_FIELD_OPTIONS,
  getSystemSettings,
  saveSystemSettings,
} from '@/api/systemSettings'
import { useDisplaySettingsStore } from '@/stores/displaySettings'
import { DEFAULT_PROJECT_ASSIGNMENT_UI, DEFAULT_TASK_STATUS_UI, taskStatusLabel } from '@/utils/taskStatus'

const loading = ref(false)
const saving = ref(false)
const taskDefaultDeadlineTime = ref('18:00:00')

const taskOrderDraft = ref<string[]>([])
const taskColorsDraft = ref<Record<string, string>>({ ...DEFAULT_TASK_STATUS_UI.colors })
const assignColorsDraft = ref<Record<string, string>>({ ...DEFAULT_PROJECT_ASSIGNMENT_UI.colors })

const whExportKeys = ref<string[]>([])

const dragFromIndex = ref<number | null>(null)
const displayStore = useDisplaySettingsStore()

function cloneTaskUiFromDefaults() {
  taskOrderDraft.value = [...DEFAULT_TASK_STATUS_UI.order]
  taskColorsDraft.value = { ...DEFAULT_TASK_STATUS_UI.colors }
}

function parseTaskUiFromSettingsJson(raw: string) {
  try {
    const o = JSON.parse(raw) as { order?: string[]; colors?: Record<string, string> }
    if (!o.order?.length) {
      cloneTaskUiFromDefaults()
      return
    }
    taskOrderDraft.value = [...o.order]
    taskColorsDraft.value = { ...DEFAULT_TASK_STATUS_UI.colors, ...o.colors }
  } catch {
    cloneTaskUiFromDefaults()
  }
}

function parseAssignFromSettingsJson(raw: string) {
  try {
    const o = JSON.parse(raw) as { colors?: Record<string, string> }
    assignColorsDraft.value = {
      ...DEFAULT_PROJECT_ASSIGNMENT_UI.colors,
      ...(o.colors || {}),
    }
  } catch {
    assignColorsDraft.value = { ...DEFAULT_PROJECT_ASSIGNMENT_UI.colors }
  }
}

function defaultWhExportKeys(): string[] {
  return ['seq', 'taskId', 'taskTitle', 'projectTitle', 'projectCreatedAt', 'taskAssignedAt', 'assignee', 'reworkCount', 'hours']
}

function parseWhExportKeys(raw: string) {
  try {
    const arr = JSON.parse(raw) as string[]
    const allowed = new Set(WORK_HOUR_EXPORT_FIELD_OPTIONS.map((o) => o.key))
    if (Array.isArray(arr) && arr.length) {
      const next = arr.filter((k) => typeof k === 'string' && allowed.has(k))
      if (next.length) return next
    }
  } catch {
    /* use default */
  }
  return defaultWhExportKeys()
}

async function load() {
  loading.value = true
  try {
    const m = await getSystemSettings()
    taskDefaultDeadlineTime.value = m[SYSTEM_SETTING_KEYS.taskDefaultSubmitDeadlineTime] ?? '18:00:00'
    parseTaskUiFromSettingsJson(m[SYSTEM_SETTING_KEYS.taskStatusUi] || '')
    parseAssignFromSettingsJson(m[SYSTEM_SETTING_KEYS.projectAssignmentUi] || '')
    whExportKeys.value = parseWhExportKeys(m[SYSTEM_SETTING_KEYS.workHourSimpleExportColumns] || '')
  } catch {
    ElMessage.warning('无法加载系统设置')
  } finally {
    loading.value = false
  }
}

async function save() {
  saving.value = true
  try {
    const taskStatusPayload = JSON.stringify({
      order: taskOrderDraft.value,
      colors: { ...taskColorsDraft.value },
    })
    const assignPayload = JSON.stringify({
      colors: { ...assignColorsDraft.value },
    })
    if (!whExportKeys.value.length) {
      ElMessage.warning('请至少勾选一项「简版导出」列')
      return
    }
    await saveSystemSettings({
      [SYSTEM_SETTING_KEYS.taskDefaultSubmitDeadlineTime]: taskDefaultDeadlineTime.value,
      [SYSTEM_SETTING_KEYS.taskStatusUi]: taskStatusPayload,
      [SYSTEM_SETTING_KEYS.projectAssignmentUi]: assignPayload,
      [SYSTEM_SETTING_KEYS.workHourSimpleExportColumns]: JSON.stringify(whExportKeys.value),
    })
    ElMessage.success('已保存')
    await load()
    displayStore.$patch({ loaded: false })
    await displayStore.reload()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '保存失败')
  } finally {
    saving.value = false
  }
}

function resetTaskStatusUi() {
  cloneTaskUiFromDefaults()
  ElMessage.info('已恢复任务状态默认顺序与颜色（请点击「保存本页设置」生效）')
}

function resetProjectAssignmentUi() {
  assignColorsDraft.value = { ...DEFAULT_PROJECT_ASSIGNMENT_UI.colors }
  ElMessage.info('已恢复项目分配状态默认颜色（请点击「保存本页设置」生效）')
}

function onDragStart(e: DragEvent, idx: number) {
  dragFromIndex.value = idx
  e.dataTransfer?.setData('text/plain', String(idx))
  e.dataTransfer!.effectAllowed = 'move'
}

function onDrop(e: DragEvent, idx: number) {
  e.preventDefault()
  const from = dragFromIndex.value ?? Number(e.dataTransfer?.getData('text/plain'))
  dragFromIndex.value = null
  if (Number.isNaN(from) || from === idx) return
  const arr = [...taskOrderDraft.value]
  const [item] = arr.splice(from, 1)
  arr.splice(idx, 0, item)
  taskOrderDraft.value = arr
}

onMounted(load)
</script>

<template>
  <div class="system-settings-page max-w-4xl mx-auto space-y-6">
    <div class="wh-card p-8 bg-gradient-to-br from-slate-50 via-white to-indigo-50/40 border border-slate-200/90 shadow-sm">
      <div class="flex flex-wrap items-start justify-between gap-4 mb-2">
        <div>
          <h2 class="text-xl font-semibold text-[#0f172a] tracking-tight">系统设置</h2>
          <p class="text-sm text-slate-600 mt-2 leading-relaxed">
            集中管理全局默认参数、任务状态与项目分配状态的展示颜色及列表排序优先级。
          </p>
        </div>
        <el-tag type="info" effect="plain" class="shrink-0">管理员</el-tag>
      </div>
    </div>

    <div v-loading="loading" class="wh-card p-8 border border-slate-200/90 shadow-sm space-y-10">
      <div>
        <div class="flex items-center gap-2 mb-1">
          <span
            class="inline-flex h-8 w-8 rounded-lg bg-[#3b82f6]/15 text-[#2563eb] items-center justify-center text-sm font-bold"
          >
            任务
          </span>
          <h3 class="text-base font-semibold text-[#0f172a]">任务分配默认值</h3>
        </div>
        <p class="text-sm text-slate-500 mb-4 mt-1">
          分配新任务时未填写「提交截止」则使用<strong>当天</strong>的下列时刻（服务器时区）。
        </p>
        <el-form label-position="top" class="max-w-md">
          <el-form-item label="默认提交截止时刻（当天）">
            <el-time-picker v-model="taskDefaultDeadlineTime" value-format="HH:mm:ss" placeholder="选择时间" class="!w-full" />
          </el-form-item>
        </el-form>
      </div>

      <div class="border-t border-slate-100 pt-8">
        <div class="flex flex-wrap items-center justify-between gap-3 mb-2">
          <div class="flex items-center gap-2">
            <span
              class="inline-flex h-8 w-8 rounded-lg bg-rose-500/15 text-rose-600 items-center justify-center text-sm font-bold"
            >
              序
            </span>
            <h3 class="text-base font-semibold text-[#0f172a] m-0">任务状态：排序与颜色</h3>
          </div>
          <div class="flex flex-wrap gap-2">
            <el-button @click="resetTaskStatusUi">恢复任务状态默认</el-button>
          </div>
        </div>
        <p class="text-sm text-slate-500 mb-4">
          上下<strong>拖拽</strong>调整优先级（列表页按此顺序排列，未列出的状态会排在末尾）。右侧选色器设置该状态标签颜色（与任务列表、详情一致）。保存后全站登录用户通过接口拉取展示配置。
        </p>
        <ul class="space-y-2 list-none p-0 m-0 max-w-2xl">
          <li
            v-for="(code, idx) in taskOrderDraft"
            :key="code"
            draggable="true"
            class="flex flex-wrap items-center gap-3 rounded-xl border border-slate-200 bg-white px-3 py-2.5 shadow-sm cursor-grab active:cursor-grabbing"
            @dragstart="onDragStart($event, idx)"
            @dragover.prevent
            @drop="onDrop($event, idx)"
          >
            <el-icon class="text-slate-400 shrink-0"><Rank /></el-icon>
            <span class="text-sm font-medium text-slate-800 w-28 shrink-0">{{ taskStatusLabel(code) }}</span>
            <code class="text-xs text-slate-500 flex-1 min-w-[8rem]">{{ code }}</code>
            <el-color-picker v-model="taskColorsDraft[code]" show-alpha="false" class="shrink-0" />
          </li>
        </ul>
      </div>

      <div class="border-t border-slate-100 pt-8">
        <div class="flex items-center gap-2 mb-2">
          <span
            class="inline-flex h-8 w-8 rounded-lg bg-violet-500/15 text-violet-700 items-center justify-center text-sm font-bold"
          >
            表
          </span>
          <h3 class="text-base font-semibold text-[#0f172a] m-0">工时导出（简版列）</h3>
        </div>
        <p class="text-sm text-slate-500 mb-4">
          管理端「工时记录」导出 Excel 选择<strong>简版</strong>时，仅输出此处勾选的列（完整版始终包含全部列）。
        </p>
        <el-checkbox-group v-model="whExportKeys" class="flex flex-wrap gap-x-4 gap-y-2">
          <el-checkbox v-for="o in WORK_HOUR_EXPORT_FIELD_OPTIONS" :key="o.key" :label="o.key">
            {{ o.label }}
          </el-checkbox>
        </el-checkbox-group>
      </div>

      <div class="border-t border-slate-100 pt-8">
        <div class="flex flex-wrap items-center justify-between gap-3 mb-2">
          <div class="flex items-center gap-2">
            <span
              class="inline-flex h-8 w-8 rounded-lg bg-emerald-500/15 text-emerald-700 items-center justify-center text-sm font-bold"
            >
              项
            </span>
            <h3 class="text-base font-semibold text-[#0f172a] m-0">项目分配状态颜色</h3>
          </div>
          <el-button @click="resetProjectAssignmentUi">恢复分配状态默认色</el-button>
        </div>
        <p class="text-sm text-slate-500 mb-4">用于管理端项目列表「分配状态」列标签（已分配 / 未分配）。</p>
        <div class="flex flex-wrap gap-8">
          <div class="flex items-center gap-3">
            <span class="text-sm text-slate-700 w-24">未分配</span>
            <el-color-picker v-model="assignColorsDraft.UNASSIGNED" show-alpha="false" />
          </div>
          <div class="flex items-center gap-3">
            <span class="text-sm text-slate-700 w-24">已分配</span>
            <el-color-picker v-model="assignColorsDraft.ASSIGNED" show-alpha="false" />
          </div>
        </div>
      </div>

      <div class="border-t border-slate-100 pt-6">
        <el-form-item label="配置键（只读参考）" class="!mb-0 max-w-2xl">
          <div class="space-y-2 text-xs font-mono text-slate-600 bg-slate-50 rounded-lg p-3 border">
            <div>{{ SYSTEM_SETTING_KEYS.taskDefaultSubmitDeadlineTime }}</div>
            <div>{{ SYSTEM_SETTING_KEYS.taskStatusUi }}</div>
            <div>{{ SYSTEM_SETTING_KEYS.projectAssignmentUi }}</div>
            <div>{{ SYSTEM_SETTING_KEYS.workHourSimpleExportColumns }}</div>
          </div>
        </el-form-item>
        <div class="flex flex-wrap gap-3 mt-6">
          <el-button type="primary" :loading="saving" @click="save">保存本页设置</el-button>
          <el-button @click="load">重新加载</el-button>
        </div>
      </div>
    </div>

    <div class="wh-card p-6 border border-dashed border-slate-200 bg-slate-50/60 text-sm text-slate-600">
      <p class="font-medium text-slate-700 mb-2">说明</p>
      <ul class="list-disc pl-5 space-y-1">
        <li>新建任务未填标题时，标题默认为<strong>项目名称</strong>。</li>
        <li>
          任务列表排序使用「任务状态」中的 <code class="text-xs bg-white px-1 rounded">order</code> 顺序；管理员与员工任务列表均生效。
        </li>
      </ul>
    </div>
  </div>
</template>
