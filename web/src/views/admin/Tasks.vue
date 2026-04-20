<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue'
import { useListAutoRefresh } from '@/utils/useListAutoRefresh'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import * as tasksApi from '@/api/tasks'
import type { Task } from '@/api/tasks'
import * as projectsApi from '@/api/projects'
import * as usersApi from '@/api/users'
import type { Project } from '@/api/projects'
import type { User } from '@/api/users'
import { normalizePage } from '@/utils/pageData'
import {
  SYSTEM_SETTING_KEYS,
  getSystemSettings,
} from '@/api/systemSettings'
import { useDisplaySettingsStore } from '@/stores/displaySettings'
import { taskStatusLabel, taskStatusTagProps } from '@/utils/taskStatus'
import { adminListRowSeq } from '@/utils/adminListSeq'
import {
  assigneeSelectLabel,
  projectMinLevelScore,
  userEffectiveLabel,
  usersEligibleForProject,
} from '@/utils/taskAssigneeOptions'
import { isElMessageBoxCancel } from '@/utils/elMessageBox'
import { dateRangeShortcuts, localYmd } from '@/utils/listDateQuery'

const router = useRouter()
const displaySettings = useDisplaySettingsStore()

function goInspect(taskId: number, hash?: string) {
  const h = hash ? `#${hash}` : ''
  void router.push(`/admin/task/${taskId}${h}`)
}

const TASK_STATUSES = [
  'PENDING_ACCEPT',
  'REJECT_PENDING',
  'IN_PROGRESS',
  'PENDING_REVIEW',
  'SENT_BACK',
  'EXPIRED',
  'COMPLETED',
  'CANCELLED',
] as const

const TASK_STATUS_OPTIONS = TASK_STATUSES.map((s) => ({ value: s, label: taskStatusLabel(s) }))

const loading = ref(false)
const rows = ref<Task[]>([])
const total = ref(0)
const page = reactive({ current: 1, size: 20 })
const statusFilter = ref<string | undefined>(undefined)
/** 为 true 时仅显示在办（排除已完成/已过期/已取消），与状态筛选互斥 */
const activeOnly = ref(false)
const projectFilter = ref<number | undefined>(undefined)
const assigneeFilter = ref<number | undefined>(undefined)
const keyword = ref('')
/** 创建时间范围 [开始, 结束]，YYYY-MM-DD，与其它筛选组合查询 */
const createdRange = ref<string[] | null>(null)
/** 为 true 时按本地日历「今天」筛选任务创建日，与日期范围可切换；改选手动范围会自动关闭 */
const onlyTodayCreated = ref(false)

const projectOptions = ref<Project[]>([])
const userOptions = ref<User[]>([])

const assignOpen = ref(false)
const assignForm = reactive({
  projectId: undefined as number | undefined,
  assigneeId: undefined as number | undefined,
  title: '',
  submitDeadline: '' as string,
})
const assigning = ref(false)

const sendBackOpen = ref(false)
const sendBackTaskId = ref<number | null>(null)
const sendBackFromCompleted = ref(false)
const sendBackForm = reactive({
  reason: '',
  reworkDeadline: '',
  preserveExistingWorklog: false,
})
const sendBackLoading = ref(false)

const editOpen = ref(false)
const editLoading = ref(false)
const editTaskId = ref<number | null>(null)
const editForm = reactive({ title: '', submitDeadline: '' as string })
const savingEdit = ref(false)

function taskOpEditable(status: string | undefined) {
  return status !== 'COMPLETED' && status !== 'CANCELLED' && status !== 'EXPIRED'
}

function assertSubmitDeadlineInFutureOrToast(deadlineStr: string | undefined | null): boolean {
  if (deadlineStr == null || String(deadlineStr).trim() === '') return true
  const raw = String(deadlineStr).trim()
  const normalized = raw.includes('T') ? raw : raw.replace(' ', 'T')
  const ms = Date.parse(normalized)
  if (Number.isNaN(ms)) {
    ElMessage.warning('提交截止时间格式无效')
    return false
  }
  if (ms <= Date.now()) {
    ElMessage.warning('提交截止时间不能早于当前时间，请重新选择')
    return false
  }
  return true
}

async function loadOptions() {
  try {
    const [p, u] = await Promise.all([
      projectsApi.listProjects({ page: 1, size: 500, assignmentStatus: 'UNASSIGNED' }),
      usersApi.listUsers({ page: 1, size: 200 }),
    ])
    projectOptions.value = normalizePage<Project>(p as never).rows
    userOptions.value = normalizePage<User>(u as never).rows.filter((x) => x.role === 'USER')
  } catch {
    /* ignore */
  }
}

const selectedAssignProject = computed(() => projectOptions.value.find((p) => p.id === assignForm.projectId))

const assigneeOptionsFiltered = computed(() =>
  usersEligibleForProject(userOptions.value, selectedAssignProject.value),
)

watch(
  () => assignForm.projectId,
  () => {
    const id = assignForm.assigneeId
    if (id == null) return
    if (!assigneeOptionsFiltered.value.some((u) => u.id === id)) {
      assignForm.assigneeId = undefined
    }
  },
)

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
  onFilterChange()
}

async function load() {
  loading.value = true
  try {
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
      status: activeOnly.value ? undefined : statusFilter.value || undefined,
      projectId: projectFilter.value,
      assigneeId: assigneeFilter.value,
      keyword: keyword.value || undefined,
      activeOnly: activeOnly.value || undefined,
      createdFrom: cf,
      createdTo: ct,
    })
    const n = normalizePage<Task>(data as never)
    rows.value = n.rows
    total.value = n.total
  } catch {
    rows.value = []
    total.value = 0
    ElMessage.warning('无法加载任务列表')
  } finally {
    loading.value = false
  }
}

let syncingTaskListPref = false

async function persistTaskListActiveOnly() {
  if (syncingTaskListPref) return
  try {
    await usersApi.updateMyTaskListActiveOnly(activeOnly.value)
  } catch {
    ElMessage.warning('保存「仅看在办」偏好失败')
  }
}

onMounted(async () => {
  void loadOptions()
  syncingTaskListPref = true
  try {
    const me = await usersApi.getMe()
    activeOnly.value = me.taskListActiveOnly === true
  } catch {
    /* 默认 false */
  }
  await nextTick()
  syncingTaskListPref = false
  load()
})
useListAutoRefresh(() => load(), 25000)

function onPageChange(p: number) {
  page.current = p
  load()
}

function onSizeChange(s: number) {
  page.size = s
  page.current = 1
  load()
}

function onFilterChange() {
  page.current = 1
  load()
}

function search() {
  page.current = 1
  load()
}

/** 根据「当天 + 设置中的时分秒」生成与 el-date-picker 一致的字符串 */
function buildDefaultSubmitDeadline(timeHms: string) {
  const raw = (timeHms || '18:00:00').trim().split(':')
  const hh = Math.min(23, Math.max(0, parseInt(raw[0] || '18', 10) || 18))
  const mm = Math.min(59, Math.max(0, parseInt(raw[1] || '0', 10) || 0))
  const ss = Math.min(59, Math.max(0, parseInt(raw[2] || '0', 10) || 0))
  const pad = (n: number) => String(n).padStart(2, '0')
  const d = new Date()
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(hh)}:${pad(mm)}:${pad(ss)}`
}

async function openAssign() {
  await loadOptions()
  assignForm.projectId = undefined
  assignForm.assigneeId = undefined
  assignForm.title = ''
  assignForm.submitDeadline = ''
  try {
    const settings = await getSystemSettings()
    const t = settings[SYSTEM_SETTING_KEYS.taskDefaultSubmitDeadlineTime]
    if (t) {
      assignForm.submitDeadline = buildDefaultSubmitDeadline(t)
    }
  } catch {
    assignForm.submitDeadline = buildDefaultSubmitDeadline('18:00:00')
  }
  assignOpen.value = true
}

async function submitAssign() {
  if (!assignForm.projectId || !assignForm.assigneeId) {
    ElMessage.warning('请选择项目与负责人')
    return
  }
  if (!assertSubmitDeadlineInFutureOrToast(assignForm.submitDeadline)) return
  assigning.value = true
  try {
    const body: Record<string, unknown> = {
      projectId: assignForm.projectId,
      assigneeId: assignForm.assigneeId,
      title: assignForm.title || undefined,
    }
    if (assignForm.submitDeadline) {
      body.submitDeadline = assignForm.submitDeadline
    }
    await tasksApi.createTask(body)
    ElMessage.success('已分配任务')
    assignOpen.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '分配失败')
  } finally {
    assigning.value = false
  }
}

async function onReviewApprove(row: Task) {
  try {
    await ElMessageBox.confirm('确认审核通过？', '提示', { type: 'warning' })
    await tasksApi.reviewApproveTask(row.id)
    ElMessage.success('已通过')
    await load()
  } catch (e: unknown) {
    if (isElMessageBoxCancel(e)) return
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  }
}

function openSendBack(row: Task) {
  sendBackTaskId.value = row.id
  sendBackFromCompleted.value = row.status === 'COMPLETED'
  sendBackForm.reason = ''
  sendBackForm.reworkDeadline = ''
  sendBackForm.preserveExistingWorklog = false
  sendBackOpen.value = true
}

async function submitSendBack() {
  if (!sendBackForm.reason.trim()) {
    ElMessage.warning('请填写打回原因')
    return
  }
  if (sendBackTaskId.value == null) return
  sendBackLoading.value = true
  try {
    await tasksApi.sendBackTask(sendBackTaskId.value, {
      reason: sendBackForm.reason,
      reworkDeadline: sendBackForm.reworkDeadline || undefined,
      preserveExistingWorklog: sendBackFromCompleted.value ? sendBackForm.preserveExistingWorklog : undefined,
    })
    ElMessage.success('已打回')
    sendBackOpen.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '失败')
  } finally {
    sendBackLoading.value = false
  }
}

async function onApproveReject(row: Task, approve: boolean) {
  const fromRework = (row.reworkRound ?? 0) > 0
  const denyMsg = fromRework ? '拒绝驳回？任务将回到「进行中」，员工可继续交付并提交审核。' : '拒绝驳回？任务将回到待接受。'
  try {
    await ElMessageBox.confirm(approve ? '确认同意员工驳回？任务将取消。' : denyMsg, '审批', {
      type: 'warning',
    })
    await tasksApi.approveRejectTask(row.id, approve)
    ElMessage.success('已处理')
    await load()
  } catch (e: unknown) {
    if (isElMessageBoxCancel(e)) return
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  }
}

async function openEdit(row: Task) {
  editLoading.value = true
  try {
    const t = await tasksApi.getTask(row.id)
    editTaskId.value = t.id
    editForm.title = t.title || ''
    const sd = t.submitDeadline
    editForm.submitDeadline =
      sd != null && sd !== ''
        ? String(sd).replace('T', ' ').slice(0, 19)
        : ''
    editOpen.value = true
  } catch {
    ElMessage.error('加载任务失败')
  } finally {
    editLoading.value = false
  }
}

async function submitEdit() {
  if (editTaskId.value == null) return
  if (!editForm.title.trim()) {
    ElMessage.warning('请填写任务标题')
    return
  }
  if (!assertSubmitDeadlineInFutureOrToast(editForm.submitDeadline)) return
  savingEdit.value = true
  try {
    await tasksApi.updateTask(editTaskId.value, {
      title: editForm.title.trim(),
      submitDeadline: editForm.submitDeadline || undefined,
    })
    ElMessage.success('已更新，负责人将收到通知')
    editOpen.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '保存失败')
  } finally {
    savingEdit.value = false
  }
}

function fmtStdHour(v: Task['stdWorkHour'] | Task['negotiationBaselineHours']) {
  if (v === undefined || v === null || (v as unknown) === '') return '—'
  return `${v} h`
}

function fmtDateTime(s?: string | null) {
  if (!s) return '—'
  return String(s).replace('T', ' ').replace(/\.\d+$/, '').trim()
}

async function onWithdraw(row: Task) {
  try {
    await ElMessageBox.confirm('确认撤回该任务？将标记为已取消并通知负责人。', '撤回任务', { type: 'warning' })
    await tasksApi.withdrawTask(row.id)
    ElMessage.success('已撤回')
    await load()
  } catch (e: unknown) {
    if (isElMessageBoxCancel(e)) return
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  }
}

async function onRemind(row: Task) {
  try {
    await tasksApi.remindTask(row.id)
    ElMessage.success('已向负责人发送提醒')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '发送失败')
  }
}

async function onDelete(row: Task) {
  try {
    await ElMessageBox.confirm(`确定删除任务 #${row.id}「${row.title}」？删除后不可恢复。`, '删除任务', { type: 'warning' })
    await tasksApi.deleteTask(row.id)
    ElMessage.success('已删除')
    await load()
  } catch (e: unknown) {
    if (isElMessageBoxCancel(e)) return
    ElMessage.error(e instanceof Error ? e.message : '删除失败')
  }
}
</script>

<template>
  <div class="wh-card p-6">
    <div class="flex flex-wrap items-center justify-between gap-4 mb-2">
      <h2 class="text-lg font-semibold text-[#0f172a] m-0">任务管理</h2>
      <el-button type="primary" @click="openAssign">分配任务</el-button>
    </div>
    <p class="text-xs text-slate-500 mb-4 m-0">
      「仅看在办」与当前登录账号绑定并写入数据库，换浏览器或设备后自动恢复。
    </p>
    <div class="flex flex-col gap-3 mb-6">
    <div class="flex flex-wrap gap-2 items-center">
      <el-input v-model="keyword" placeholder="任务标题或任务ID" clearable class="!w-72" @keyup.enter="search" />
      <el-select
        v-model="projectFilter"
        placeholder="项目名称"
        clearable
        filterable
        class="!w-48"
        @change="onFilterChange"
      >
        <el-option v-for="proj in projectOptions" :key="proj.id" :label="`${proj.name} (#${proj.id})`" :value="proj.id" />
      </el-select>
      <el-select
        v-model="assigneeFilter"
        placeholder="负责人"
        clearable
        filterable
        class="!w-40"
        @change="onFilterChange"
      >
        <el-option v-for="u in userOptions" :key="u.id" :label="`${userEffectiveLabel(u)} (#${u.id})`" :value="u.id" />
      </el-select>
      <el-select
        v-model="statusFilter"
        placeholder="状态筛选"
        clearable
        class="!w-44"
        :disabled="activeOnly"
        @change="onFilterChange"
      >
        <el-option v-for="opt in TASK_STATUS_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
      </el-select>
      <div class="flex items-center gap-2 h-8 px-2 rounded-lg border border-slate-200 bg-slate-50/80">
        <el-switch
          v-model="activeOnly"
          size="small"
          @change="
            () => {
              persistTaskListActiveOnly()
              onFilterChange()
            }
          "
        />
        <span class="text-xs text-slate-600 whitespace-nowrap">仅看在办</span>
      </div>
      <el-button type="primary" @click="search">查询</el-button>
    </div>
    <div class="flex flex-wrap gap-2 items-center">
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
          @change="onFilterChange"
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
    </div>
    <div class="overflow-x-auto rounded-lg border border-slate-200/80">
    <el-table v-loading="loading" :data="rows" stripe empty-text="暂无数据" class="min-w-[1320px]">
      <el-table-column label="序列" width="72" align="center">
        <template #default="{ $index }">{{ adminListRowSeq(page.current, page.size, $index) }}</template>
      </el-table-column>
      <el-table-column prop="id" label="任务ID" width="88" />
      <el-table-column prop="title" label="任务标题" min-width="200" />
      <el-table-column label="状态" width="120">
        <template #default="{ row }">
          <el-tag size="small" v-bind="taskStatusTagProps(row.status, displaySettings.taskStatusUi)">
            {{ taskStatusLabel(row.status) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column
        label="初次工时（分配时）"
        min-width="178"
        header-cell-class-name="wh-th-nowrap"
      >
        <template #default="{ row }">{{ fmtStdHour(row.stdWorkHour) }}</template>
      </el-table-column>
      <el-table-column
        label="当前约定工时（协商后）"
        min-width="178"
        header-cell-class-name="wh-th-nowrap"
      >
        <template #default="{ row }">{{ fmtStdHour(row.negotiationBaselineHours) }}</template>
      </el-table-column>
      <el-table-column
        label="项目实际结算工时"
        min-width="160"
        header-cell-class-name="wh-th-nowrap"
      >
        <template #default="{ row }">{{ fmtStdHour(row.projectSettlementWorkHours) }}</template>
      </el-table-column>
      <el-table-column label="项目名称" min-width="140" show-overflow-tooltip>
        <template #default="{ row }">{{ row.projectName || row.projectId || '—' }}</template>
      </el-table-column>
      <el-table-column label="负责人" min-width="120" show-overflow-tooltip>
        <template #default="{ row }">{{ row.assigneeName || row.assigneeId || '—' }}</template>
      </el-table-column>
      <el-table-column label="创建时间" width="172">
        <template #default="{ row }">{{ fmtDateTime(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="修改时间" width="172">
        <template #default="{ row }">{{ fmtDateTime(row.updatedAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" min-width="460" fixed="right">
        <template #default="{ row }">
          <div class="flex flex-wrap items-center justify-end gap-x-0.5 gap-y-1">
            <el-button link type="primary" @click="goInspect(row.id)">查看详情</el-button>
            <el-button
              v-if="row.status === 'PENDING_REVIEW'"
              link
              type="warning"
              @click="goInspect(row.id, 'review')"
            >
              查看交付说明
            </el-button>
            <template v-if="taskOpEditable(row.status)">
              <el-button link type="primary" @click="openEdit(row)">更新任务</el-button>
              <el-button link type="warning" @click="onRemind(row)">重发提醒</el-button>
              <el-button link type="danger" @click="onWithdraw(row)">撤回</el-button>
            </template>
            <el-button link type="danger" @click="onDelete(row)">删除</el-button>
            <el-button
              v-if="row.status === 'PENDING_REVIEW'"
              link
              type="success"
              @click="onReviewApprove(row)"
            >
              审核通过
            </el-button>
            <el-button
              v-if="row.status === 'PENDING_REVIEW' || row.status === 'COMPLETED'"
              link
              type="warning"
              @click="openSendBack(row)"
            >
              打回
            </el-button>
            <el-button v-if="row.status === 'REJECT_PENDING'" link type="danger" @click="onApproveReject(row, true)">
              驳回审批(同意)
            </el-button>
            <el-button v-if="row.status === 'REJECT_PENDING'" link type="primary" @click="onApproveReject(row, false)">
              驳回审批(拒绝)
            </el-button>
          </div>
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
        :page-sizes="[10, 15, 20, 50, 100]"
        @current-change="onPageChange"
        @size-change="onSizeChange"
      />
    </div>

    <el-dialog v-model="assignOpen" title="分配任务" width="520px" destroy-on-close @open="loadOptions">
      <el-form label-position="top">
        <el-form-item label="项目名称" required>
          <el-select v-model="assignForm.projectId" filterable placeholder="选择项目" class="!w-full">
            <el-option v-for="proj in projectOptions" :key="proj.id" :label="`${proj.name} (#${proj.id})`" :value="proj.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="负责人 assigneeId" required>
          <el-select
            v-model="assignForm.assigneeId"
            filterable
            placeholder="选择员工（随所选项目等级要求筛选）"
            class="!w-full"
          >
            <el-option
              v-for="u in assigneeOptionsFiltered"
              :key="u.id"
              :label="assigneeSelectLabel(u)"
              :value="u.id"
            />
          </el-select>
          <p v-if="selectedAssignProject" class="text-xs text-slate-500 m-0 mt-1">
            当前项目最低等级分 {{ projectMinLevelScore(selectedAssignProject) }}；选项中含头衔与等级分。
          </p>
          <p v-if="assignForm.projectId && assigneeOptionsFiltered.length === 0" class="text-xs text-amber-600 m-0 mt-1">
            暂无满足条件的员工，请换项目或调整员工等级分 / 项目等级下限。
          </p>
        </el-form-item>
        <el-form-item label="任务标题">
          <el-input v-model="assignForm.title" placeholder="可选；不填则为项目名称（不加后缀）" />
        </el-form-item>
        <el-form-item label="提交截止 submitDeadline">
          <el-date-picker
            v-model="assignForm.submitDeadline"
            type="datetime"
            value-format="YYYY-MM-DD HH:mm:ss"
            placeholder="默认取自系统设置（当天该时刻）"
            class="!w-full"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="assignOpen = false">取消</el-button>
        <el-button type="primary" :loading="assigning" @click="submitAssign">确定</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="editOpen" title="更新任务" width="560px" destroy-on-close>
      <el-form v-loading="editLoading" label-position="top">
        <el-form-item label="任务标题" required>
          <el-input v-model="editForm.title" placeholder="任务标题" />
        </el-form-item>
        <el-form-item label="提交截止时间">
          <el-date-picker
            v-model="editForm.submitDeadline"
            type="datetime"
            value-format="YYYY-MM-DD HH:mm:ss"
            placeholder="可选"
            class="!w-full"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editOpen = false">取消</el-button>
        <el-button type="primary" :loading="savingEdit" @click="submitEdit">保存更新</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="sendBackOpen" title="打回任务" width="640px" destroy-on-close>
      <el-form label-position="top">
        <el-form-item label="打回说明（支持 HTML，可直接粘贴富文本）" required>
          <el-input v-model="sendBackForm.reason" type="textarea" :rows="8" placeholder="请说明需要补充或修改的内容" />
        </el-form-item>
        <el-form-item label="返工截止（可选）">
          <el-date-picker
            v-model="sendBackForm.reworkDeadline"
            type="datetime"
            value-format="YYYY-MM-DD HH:mm:ss"
            placeholder="不填则默认约 7 天后"
            class="!w-full"
          />
        </el-form-item>
        <el-form-item v-if="sendBackFromCompleted" label="">
          <el-checkbox v-model="sendBackForm.preserveExistingWorklog">
            保持原入账工时与记录时间（不撤销工时记录；再次通过后不新增记录）
          </el-checkbox>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="sendBackOpen = false">取消</el-button>
        <el-button type="primary" :loading="sendBackLoading" @click="submitSendBack">确定打回</el-button>
      </template>
    </el-dialog>

  </div>
</template>

<style scoped>
:deep(.wh-th-nowrap .cell) {
  white-space: nowrap;
}
</style>
