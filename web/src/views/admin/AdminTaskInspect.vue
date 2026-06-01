<script setup lang="ts">
import { computed, nextTick, reactive, ref, watch, onMounted } from 'vue'
import { useTaskDetailPoll } from '@/composables/useTaskDetailPoll'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Document, Download, WarningFilled } from '@element-plus/icons-vue'
import * as tasksApi from '@/api/tasks'
import type { Task, TaskAttachmentVo } from '@/api/tasks'
import TaskDeliveryFlowPanel from '@/components/task/TaskDeliveryFlowPanel.vue'
import { useDisplaySettingsStore } from '@/stores/displaySettings'
import { useTaskRemain } from '@/composables/useTaskRemain'
import { taskStatusLabel, taskStatusTagProps } from '@/utils/taskStatus'
import {
  extOf,
  isImageName,
  isPdfName,
  isVideoName,
  resolveFileUrl,
  triggerFileDownload,
} from '@/utils/fileUrl'
import { isElMessageBoxCancel } from '@/utils/elMessageBox'

const imagePreviewVisible = ref(false)
const imagePreviewUrls = ref<string[]>([])
const imagePreviewInitialIndex = ref(0)

const route = useRoute()
const router = useRouter()
const displaySettings = useDisplaySettingsStore()
const taskId = computed(() => Number(route.params.id))
const loading = ref(true)
const task = ref<Task | null>(null)

/** 与员工端一致：进行中 / 已打回时显示提交截止倒计时与 15 分钟提醒 */
const remainEnabled = computed(
  () => task.value?.status === 'IN_PROGRESS' || task.value?.status === 'SENT_BACK'
)
const taskIdRef = computed(() => (Number.isFinite(taskId.value) ? taskId.value : undefined))
const effectiveDeadlineForRemain = computed(() => {
  const t = task.value
  if (!t) return null
  const s = t.submitDeadline
  const r = t.reworkDeadline
  if (t.status === 'SENT_BACK' && r) {
    if (!s) return r
    const msS = Date.parse(String(s).includes('T') ? String(s) : String(s).replace(' ', 'T'))
    const msR = Date.parse(String(r).includes('T') ? String(r) : String(r).replace(' ', 'T'))
    if (Number.isNaN(msS)) return r
    if (Number.isNaN(msR)) return s
    return msS >= msR ? s : r
  }
  return s ?? null
})
const { secondsToDeadline, warn15Min } = useTaskRemain(taskIdRef, remainEnabled, effectiveDeadlineForRemain)

const showSeparateReworkDeadline = computed(() => {
  const t = task.value
  if (!t?.reworkDeadline) return false
  if (!t.submitDeadline) return true
  const a = String(t.reworkDeadline).replace(/\.\d+$/, '').replace('T', ' ').trim()
  const b = String(t.submitDeadline).replace(/\.\d+$/, '').replace('T', ' ').trim()
  return a !== b
})

const delayApproveMode = ref<'15' | '30' | 'custom'>('15')
const delayApproveCustomMinutes = ref(60)

const sendBackOpen = ref(false)
const sendBackForm = reactive({
  reason: '',
  reworkDeadline: '' as string,
  /** 仅「已完成」打回：保留原 work_log，再次通过审核不新增记录、不改变记录时间 */
  preserveExistingWorklog: false,
})
const sendBackLoading = ref(false)
const undoSendBackLoading = ref(false)

function fmtDateTime(s?: string | null) {
  if (!s) return '—'
  return s.replace('T', ' ').replace(/\.\d+$/, '').trim()
}

function fmtStdHour(v: Task['stdWorkHour'] | null | undefined) {
  if (v === undefined || v === null || v === '') return '—'
  return `${v} 小时`
}

function fmtHourSimple(v: Task['negotiationBaselineHours'] | Task['initialWorkHours'] | null | undefined) {
  if (v === undefined || v === null || v === '') return '—'
  return `${v} 小时`
}

function fmtSec(s: number | null) {
  if (s == null) return '—'
  const h = Math.floor(s / 3600)
  const m = Math.floor((s % 3600) / 60)
  const sec = s % 60
  return `${h}时${m}分${sec}秒`
}

function downloadAttachment(row: TaskAttachmentVo) {
  triggerFileDownload(row.url || '', row.originalName || 'download', row.objectKey)
}

async function load() {
  loading.value = true
  try {
    task.value = await tasksApi.getTask(taskId.value)
    await nextTick()
    scrollToHashTarget()
  } catch {
    task.value = null
    ElMessage.error('无法加载任务')
  } finally {
    loading.value = false
  }
}

watch(
  () => route.params.id,
  () => void load(),
  { immediate: true }
)

const pollEnabled = computed(() => !!task.value && !loading.value)

function taskPollSignatureAdmin(t: tasksApi.Task | null) {
  if (!t) return ''
  return JSON.stringify({
    status: t.status,
    timeline: t.timeline,
    pendingDelayMinutes: t.pendingDelayMinutes,
    delayCount: t.delayCount,
    submitDeadline: t.submitDeadline,
    reworkDeadline: t.reworkDeadline,
    reworkRound: t.reworkRound,
    updatedAt: t.updatedAt,
    undoSendBackAvailable: t.undoSendBackAvailable,
  })
}

async function pollAdmin() {
  if (!Number.isFinite(taskId.value)) return
  try {
    const t = await tasksApi.getTask(taskId.value)
    if (!task.value) {
      task.value = t
      return
    }
    if (taskPollSignatureAdmin(task.value) === taskPollSignatureAdmin(t)) return
    task.value = t
  } catch {
    /* 忽略 */
  }
}

useTaskDetailPoll(pollAdmin, pollEnabled, 4500)

watch(
  () => route.hash,
  async () => {
    await nextTick()
    scrollToHashTarget()
  }
)

function backList() {
  router.push('/admin/tasks')
}

function scrollToHashTarget() {
  const h = (route.hash || window.location.hash || '').replace(/^#/, '')
  if (h === 'reject' || h === 'employee-reject') {
    document.getElementById('task-employee-reject-approval')?.scrollIntoView({ behavior: 'smooth', block: 'start' })
  } else if (h === 'delivery' || h === 'review' || h === 'delivery-review') {
    document.getElementById('task-review-actions')?.scrollIntoView({ behavior: 'smooth', block: 'start' })
  } else if (h === 'delay') {
    document.getElementById('task-delay-approval')?.scrollIntoView({ behavior: 'smooth', block: 'start' })
  }
}

function resolveDelayApproveMinutes(): number {
  if (delayApproveMode.value === '15') return 15
  if (delayApproveMode.value === '30') return 30
  const n = Math.floor(Number(delayApproveCustomMinutes.value))
  return Number.isFinite(n) && n >= 1 ? n : NaN
}

async function onApproveDelay(approve: boolean) {
  if (!task.value) return
  let mins = 0
  if (approve) {
    mins = resolveDelayApproveMinutes()
    if (!Number.isFinite(mins) || mins < 1) {
      ElMessage.warning('自定义时需填写至少 1 分钟的正整数')
      return
    }
  }
  try {
    const msg = approve ? `确认同意延长提交截止 ${mins} 分钟？` : '确认拒绝本次延期申请？'
    await ElMessageBox.confirm(msg, '延期审批', { type: approve ? 'warning' : 'info' })
  } catch {
    return
  }
  try {
    const updated = await tasksApi.approveDelayTask(task.value.id, approve, approve ? mins : undefined)
    if (updated) {
      task.value = updated
    }
    ElMessage.success(approve ? '已同意延期' : '已拒绝延期')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  }
}

async function quickApprove() {
  if (!task.value) return
  try {
    await ElMessageBox.confirm('确认审核通过该任务？', '审核', { type: 'warning' })
    await tasksApi.reviewApproveTask(task.value.id)
    ElMessage.success('已通过')
    await load()
  } catch (e: unknown) {
    if (isElMessageBoxCancel(e)) return
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  }
}

function openSendBack() {
  sendBackForm.reason = ''
  sendBackForm.reworkDeadline = ''
  sendBackForm.preserveExistingWorklog = false
  sendBackOpen.value = true
}

async function submitSendBack() {
  if (!task.value) return
  if (!sendBackForm.reason.trim()) {
    ElMessage.warning('请填写打回说明（富文本 / 多行文本）')
    return
  }
  sendBackLoading.value = true
  try {
    await tasksApi.sendBackTask(task.value.id, {
      reason: sendBackForm.reason,
      reworkDeadline: sendBackForm.reworkDeadline || undefined,
      preserveExistingWorklog:
        task.value.status === 'COMPLETED' ? sendBackForm.preserveExistingWorklog : undefined,
    })
    ElMessage.success('已打回')
    sendBackOpen.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '打回失败')
  } finally {
    sendBackLoading.value = false
  }
}

async function submitUndoSendBack() {
  if (!task.value?.undoSendBackAvailable) return
  try {
    await ElMessageBox.confirm(
      '确认撤销本次打回？任务将恢复为打回前的状态，并删除已发给员工的「任务已打回」通知。',
      '撤销打回',
      { type: 'warning' }
    )
  } catch (e: unknown) {
    if (isElMessageBoxCancel(e)) return
    throw e
  }
  undoSendBackLoading.value = true
  try {
    await tasksApi.undoSendBackTask(task.value.id)
    ElMessage.success('已撤销打回')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  } finally {
    undoSendBackLoading.value = false
  }
}

const employeeRejectLoading = ref(false)
const denyReworkFromRejectOpen = ref(false)
const denyReworkForm = reactive({ useSame: true, newHtml: '' as string })

function hasPlainInHtml(s: string) {
  if (!s) return false
  const t = s.replace(/<[^>]+>/g, ' ').replace(/&nbsp;/g, ' ').trim()
  return t.length > 0
}

async function onApproveEmployeeReject(approve: boolean) {
  if (!task.value) return
  const fromRework = (task.value.reworkRound ?? 0) > 0
  if (fromRework && approve) {
    try {
      await ElMessageBox.confirm(
        '确认同意？任务将恢复至该次打回前状态（与「撤销打回」一致：原状态、已删工时、等级分等一并恢复）。',
        '员工驳回审批',
        { type: 'warning' }
      )
    } catch (e: unknown) {
      if (isElMessageBoxCancel(e)) return
      throw e
    }
    employeeRejectLoading.value = true
    try {
      await tasksApi.approveRejectTask(task.value.id, { approve: true })
      ElMessage.success('已恢复至打回前状态')
      await load()
    } catch (e) {
      ElMessage.error(e instanceof Error ? e.message : '操作失败')
    } finally {
      employeeRejectLoading.value = false
    }
    return
  }
  if (fromRework && !approve) {
    denyReworkForm.useSame = true
    denyReworkForm.newHtml = task.value.lastAdminSendBackContent || ''
    denyReworkFromRejectOpen.value = true
    return
  }
  const msg = approve
    ? '确认同意该申请？任务将标记为已取消。'
    : '确认拒绝该申请？任务将回到「待接受」。'
  try {
    await ElMessageBox.confirm(msg, '员工驳回审批', { type: approve ? 'warning' : 'info' })
  } catch (e: unknown) {
    if (isElMessageBoxCancel(e)) return
    throw e
  }
  employeeRejectLoading.value = true
  try {
    await tasksApi.approveRejectTask(task.value.id, { approve })
    ElMessage.success(approve ? '已同意，任务已取消' : '已拒绝申请')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  } finally {
    employeeRejectLoading.value = false
  }
}

async function submitDenyReworkFromReject() {
  if (!task.value) return
  if (denyReworkForm.useSame) {
    employeeRejectLoading.value = true
    try {
      await tasksApi.approveRejectTask(task.value.id, { approve: false, usePreviousSendBackMessage: true })
      ElMessage.success('任务已回到已打回，并沿用上次打回说明')
      denyReworkFromRejectOpen.value = false
      await load()
    } catch (e) {
      ElMessage.error(e instanceof Error ? e.message : '操作失败')
    } finally {
      employeeRejectLoading.value = false
    }
    return
  }
  if (!hasPlainInHtml(denyReworkForm.newHtml)) {
    ElMessage.warning('请填写新打回说明，或勾选「按上次打回说明」')
    return
  }
  employeeRejectLoading.value = true
  try {
    await tasksApi.approveRejectTask(task.value.id, {
      approve: false,
      usePreviousSendBackMessage: false,
      sendBackMessageHtml: denyReworkForm.newHtml,
    })
    ElMessage.success('任务已回到已打回，并更新打回说明')
    denyReworkFromRejectOpen.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  } finally {
    employeeRejectLoading.value = false
  }
}

function handleRichTextImageClick(e: MouseEvent) {
  const target = e.target as HTMLElement
  if (target.tagName === 'IMG') {
    const img = target as HTMLImageElement
    const src = img.src
    if (src) {
      const allImages: string[] = []
      document.querySelectorAll('.wh-rich-html img').forEach((imgEl) => {
        const imgSrc = (imgEl as HTMLImageElement).src
        if (imgSrc && !allImages.includes(imgSrc)) {
          allImages.push(imgSrc)
        }
      })
      imagePreviewUrls.value = allImages
      imagePreviewInitialIndex.value = allImages.indexOf(src) >= 0 ? allImages.indexOf(src) : 0
      imagePreviewVisible.value = true
    }
  }
}

onMounted(() => {
  document.addEventListener('click', (e) => {
    const target = e.target as HTMLElement
    if (target.closest('.wh-rich-html')) {
      handleRichTextImageClick(e)
    }
  })
})
</script>

<template>
  <div class="admin-task-inspect max-w-5xl space-y-6">
    <div class="wh-card p-6 flex flex-wrap items-center justify-between gap-4">
      <div>
        <h2 class="text-xl font-semibold text-[#0f172a] m-0">任务详情（管理端查阅）</h2>
        <p class="text-sm text-slate-500 mt-1 mb-0">
          自上而下：项目说明 → 附件 → 流程与交付记录 → 已打回时撤销 / 各类审批（员工驳回 / 延期 / 交付审核）；已打回任务的撤销也可在「任务管理」列表操作列点击「撤销打回」。
        </p>
      </div>
      <el-button @click="backList">返回任务列表</el-button>
    </div>

    <el-alert
      v-if="task?.status === 'PENDING_REVIEW'"
      type="warning"
      show-icon
      :closable="false"
      class="wh-card !p-4 border-amber-100"
    >
      <template #title>
        <span class="inline-flex items-center gap-2 font-semibold">
          <el-icon><WarningFilled /></el-icon>
          待审核：请在下方交付记录中核对后，于页面底部执行通过或打回。
        </span>
      </template>
    </el-alert>

    <el-alert
      v-if="task?.status === 'REJECT_PENDING'"
      type="error"
      show-icon
      :closable="false"
      class="wh-card !p-4 border-rose-100"
    >
      <template #title>
        <span class="inline-flex items-center gap-2 font-semibold">
          <el-icon><WarningFilled /></el-icon>
          员工已申请驳回任务：请在下方「员工驳回审批」中处理，或核对时间线中的说明。
        </span>
      </template>
    </el-alert>

    <el-alert
      v-if="task?.status === 'SENT_BACK' && task.undoSendBackAvailable"
      type="info"
      show-icon
      :closable="false"
      class="wh-card !p-4 border-sky-100"
    >
      <template #title>
        <div class="flex flex-wrap items-center justify-between gap-3 w-full">
          <span class="inline-flex items-center gap-2 font-semibold text-slate-800">
            任务当前为「已打回」。若打回为误操作，且员工尚未继续返工或申请驳回，可点击右侧撤销；完整说明在下方「已打回」区块。
          </span>
          <el-button
            type="primary"
            size="small"
            :loading="undoSendBackLoading"
            @click="submitUndoSendBack"
          >
            撤销本次打回
          </el-button>
        </div>
      </template>
    </el-alert>

    <el-alert
      v-else-if="task?.status === 'SENT_BACK' && !task.undoSendBackAvailable"
      type="warning"
      show-icon
      :closable="false"
      class="wh-card !p-4 border-amber-100"
    >
      <template #title>
        <span class="font-semibold text-amber-950">
          与「未领取新任务」无关：若员工在已打回页点击了<strong>继续返工</strong>或已申请<strong>打回后驳回</strong>，可撤销数据会清空。请在时间线中核对「员工已继续执行返工」等记录。若<strong>本次打回之后</strong>确实没有任何员工操作仍不可撤，多为打回时「撤销快照」未成功写入（新版本已加强落库与定时任务只更新单字段）；存量任务需技术查库或补数据。
        </span>
      </template>
    </el-alert>

    <el-skeleton v-if="loading" :rows="8" animated />
    <template v-else-if="task">
      <div class="wh-card p-6 border border-slate-200/90">
        <el-descriptions :column="2" border>
          <el-descriptions-item label="任务 ID">{{ task.id }}</el-descriptions-item>
          <el-descriptions-item label="项目 ID">{{ task.projectId ?? '—' }}</el-descriptions-item>
          <el-descriptions-item label="负责人 ID">{{ task.assigneeId ?? '—' }}</el-descriptions-item>
          <el-descriptions-item label="任务标题">{{ task.title }}</el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag v-bind="taskStatusTagProps(task.status, displaySettings.taskStatusUi)">{{
              taskStatusLabel(task.status)
            }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="项目名称">{{ task.projectName ?? '—' }}</el-descriptions-item>
          <el-descriptions-item label="负责人">{{ task.assigneeName ?? '—' }}</el-descriptions-item>
          <el-descriptions-item label="初次工时（分配时）">
            <div class="flex items-center gap-2 flex-wrap">
              <span>{{ fmtStdHour(task.stdWorkHour) }}</span>
              <span class="text-xs text-slate-400">任务下发时从项目锁定</span>
            </div>
          </el-descriptions-item>
          <el-descriptions-item label="当前约定工时（协商后）">{{
            fmtHourSimple(task.negotiationBaselineHours)
          }}</el-descriptions-item>
          <el-descriptions-item label="项目最后完成工时（实际结算）">{{
            fmtHourSimple(task.projectSettlementWorkHours)
          }}</el-descriptions-item>
          <el-descriptions-item label="返工轮次">
            <div class="flex items-center gap-2 flex-wrap">
              <span>{{ task.reworkRound ?? 0 }}</span>
              <span class="text-xs text-slate-400">每打回累计 +1，用于核定是否记返工段工时</span>
            </div>
          </el-descriptions-item>
          <el-descriptions-item label="已延期次数">{{ task.delayCount ?? 0 }} / 2</el-descriptions-item>
          <el-descriptions-item label="提交截止">{{ fmtDateTime(task.submitDeadline) }}</el-descriptions-item>
          <el-descriptions-item v-if="showSeparateReworkDeadline" label="返工截止">{{
            fmtDateTime(task.reworkDeadline)
          }}</el-descriptions-item>
          <el-descriptions-item v-if="task.pendingDelayMinutes != null" label="待审延期" :span="2">
            <span class="text-amber-800 font-medium">{{
              task.pendingDelayMinutes === 0 ? '员工已申请延期，待您设定延长时长' : `员工申请延长 ${task.pendingDelayMinutes} 分钟`
            }}</span>
          </el-descriptions-item>
        </el-descriptions>

        <el-alert
          v-if="remainEnabled && warn15Min"
          type="warning"
          show-icon
          class="mt-4"
          title="距离提交截止不足 15 分钟，请关注员工是否已按时交付。"
        />

        <div v-if="remainEnabled" class="mt-4 text-sm text-slate-600">
          距离提交截止剩余：
          <span class="font-mono font-semibold text-amber-700">{{ fmtSec(secondsToDeadline) }}</span>
        </div>
      </div>

      <div
        id="task-delay-approval"
        v-if="task.pendingDelayMinutes != null"
        class="wh-card p-6 border border-amber-200 bg-amber-50/40 scroll-mt-24"
      >
        <h3 class="text-base font-semibold text-amber-950 m-0 mb-3">审批延期申请</h3>
        <p class="text-sm text-amber-900/90 m-0 mb-3">同意时请选择顺延时长：15 分钟、30 分钟，或自定义分钟数（最长 7 天）。</p>
        <el-radio-group v-model="delayApproveMode" class="mb-3">
          <el-radio-button label="15">15 分钟</el-radio-button>
          <el-radio-button label="30">30 分钟</el-radio-button>
          <el-radio-button label="custom">自定义</el-radio-button>
        </el-radio-group>
        <div v-if="delayApproveMode === 'custom'" class="flex flex-wrap items-center gap-3 mb-4">
          <span class="text-sm text-slate-700">延长（分钟）</span>
          <el-input-number v-model="delayApproveCustomMinutes" :min="1" :max="10080" :step="1" />
        </div>
        <div class="flex flex-wrap gap-2">
          <el-button type="success" @click="onApproveDelay(true)">同意延期</el-button>
          <el-button type="danger" plain @click="onApproveDelay(false)">拒绝</el-button>
        </div>
      </div>

      <div class="wh-card p-6 border border-slate-200/90">
        <h3 class="text-base font-semibold text-[#0f172a] mb-3">项目说明（富文本）</h3>
        <div
          v-if="task.projectContent?.trim()"
          class="wh-rich-html ql-snow rounded-xl border border-slate-100 bg-white p-4"
          v-html="task.projectContent"
        />
        <el-empty v-else description="未填写" :image-size="64" />
      </div>

      <div v-if="task.projectNoFilesConfirmed" class="wh-card p-4 border border-amber-100 bg-amber-50/50">
        <el-alert type="info" show-icon :closable="false" title="项目标记为无附件" />
      </div>

      <div class="wh-card p-6 border border-slate-200/90">
        <h3 class="text-base font-semibold text-[#0f172a] mb-4 flex items-center gap-2">
          <el-icon class="text-indigo-500"><Document /></el-icon>
          项目附件
        </h3>
        <div v-if="(task.projectAttachments?.length || 0) > 0" class="space-y-6">
          <div
            v-for="f in task.projectAttachments"
            :key="`p-${f.id}-${f.fileHash}`"
            class="rounded-xl border border-slate-100 bg-slate-50/50 p-4"
          >
            <div class="flex flex-wrap items-center justify-between gap-2 mb-3">
              <span class="text-sm font-medium">{{ f.originalName || '未命名' }}</span>
              <el-button link type="primary" :icon="Download" @click="downloadAttachment(f)">下载</el-button>
            </div>
            <el-image v-if="isImageName(f.originalName, f.contentType)" :src="resolveFileUrl(f.url)" :preview-src-list="[resolveFileUrl(f.url)]" fit="contain" class="max-h-80 rounded-lg border cursor-zoom-in" />
            <video
              v-else-if="isVideoName(f.originalName, f.contentType)"
              class="w-full max-w-2xl rounded-lg bg-black"
              controls
              preload="metadata"
              :src="resolveFileUrl(f.url)"
            />
            <iframe v-else-if="isPdfName(f.originalName, f.contentType)" class="w-full h-96 rounded-lg border" :src="resolveFileUrl(f.url)" />
            <p v-else class="text-sm text-slate-500 m-0">.{{ extOf(f.originalName) || '?' }} 请下载查看</p>
          </div>
        </div>
        <el-empty v-else description="无项目级附件" :image-size="64" />
      </div>

      <TaskDeliveryFlowPanel :timeline="task.timeline" :task="task" mode="admin" />

      <div
        id="task-sent-back-undo"
        v-if="task.status === 'SENT_BACK'"
        class="wh-card p-6 border border-blue-200 bg-blue-50/30 scroll-mt-24"
      >
        <h3 class="text-base font-semibold text-slate-900 m-0 mb-2">已打回</h3>
        <p v-if="task.undoSendBackAvailable" class="text-sm text-slate-700 m-0 mb-4">
          若本次打回为误操作，且员工尚未「继续返工」或「申请驳回」，可撤销打回：任务恢复为打回前状态（含工时记录与等级分），并撤销已发给员工的「任务已打回」通知。
        </p>
        <p v-else class="text-sm text-slate-600 m-0 mb-4">
          若员工未点「继续返工/打回后驳回」，仍不可撤多为<strong>撤销快照未写入数据库</strong>（后台已修复落库方式）。当前任务需技术查表 <code>tasks.send_back_undo_snapshot</code> 是否为空；若为空且需恢复，只能由库管/开发按备份或业务规则处理。
        </p>
        <el-button
          v-if="task.undoSendBackAvailable"
          type="primary"
          :loading="undoSendBackLoading"
          @click="submitUndoSendBack"
        >
          撤销本次打回
        </el-button>
      </div>

      <div
        id="task-employee-reject-approval"
        v-if="task.status === 'REJECT_PENDING'"
        class="wh-card p-6 border border-rose-200 bg-rose-50/30 scroll-mt-24"
      >
        <h3 class="text-base font-semibold text-rose-950 m-0 mb-2">员工驳回审批</h3>
        <p v-if="(task.reworkRound ?? 0) > 0" class="text-sm text-slate-700 m-0 mb-2">
          已打回后负责人申请「不接受打回」：<strong>同意</strong>将恢复至该次打回前状态；<strong>拒绝</strong>后任务仍<strong>为已打回</strong>，可沿用或改写打回说明。
        </p>
        <p v-else class="text-sm text-slate-700 m-0 mb-2">
          待接受阶段负责人申请不接受任务：同意则任务取消；拒绝则回到「待接受」。
        </p>
        <div
          v-if="(task.reworkRound ?? 0) > 0 && task.lastAdminSendBackContent && String(task.lastAdminSendBackContent).trim()"
          class="rounded-lg border border-slate-200 bg-slate-50/80 p-3 mb-3 text-xs text-slate-600"
        >
          <div class="font-medium text-slate-800 mb-1">当时打回说明（备案）</div>
          <div class="wh-rich-html ql-snow text-sm" v-html="task.lastAdminSendBackContent" />
        </div>
        <p class="text-sm font-medium text-rose-900 m-0 mb-1">负责人本次申请说明</p>
        <div
          v-if="task.rejectReason && String(task.rejectReason).trim()"
          class="wh-rich-html ql-snow rounded-xl border border-rose-100 bg-white p-4 mb-4 text-sm"
          v-html="task.rejectReason"
        />
        <p v-else class="text-sm text-slate-500 mb-4 m-0">（员工未填写详细说明）</p>
        <div class="flex flex-wrap gap-3">
          <el-button
            type="danger"
            size="large"
            :loading="employeeRejectLoading"
            :disabled="denyReworkFromRejectOpen"
            @click="onApproveEmployeeReject(true)"
          >
            {{ (task.reworkRound ?? 0) > 0 ? '同意（恢复打回前状态）' : '同意申请（取消任务）' }}
          </el-button>
          <el-button
            type="primary"
            size="large"
            plain
            :loading="employeeRejectLoading"
            :disabled="denyReworkFromRejectOpen"
            @click="onApproveEmployeeReject(false)"
          >
            {{ (task.reworkRound ?? 0) > 0 ? '拒绝（回到已打回）' : '拒绝申请（退回待接受）' }}
          </el-button>
        </div>
      </div>

      <div
        id="task-review-actions"
        v-if="task.status === 'PENDING_REVIEW'"
        class="wh-card p-6 border border-emerald-100 bg-emerald-50/25 scroll-mt-24"
      >
        <h3 class="text-base font-semibold text-emerald-900 m-0 mb-3">审核操作</h3>
        <p class="text-sm text-slate-600 m-0 mb-4">确认交付内容符合要求后可通过；需修改请点击打回并填写说明与返工截止时间（可选）。</p>
        <div class="flex flex-wrap gap-3">
          <el-button type="success" size="large" @click="quickApprove">审核通过</el-button>
          <el-button type="warning" size="large" @click="openSendBack">打回返工</el-button>
        </div>
      </div>

      <div
        v-if="task.status === 'COMPLETED'"
        class="wh-card p-6 border border-amber-200 bg-amber-50/35 scroll-mt-24"
      >
        <h3 class="text-base font-semibold text-amber-950 m-0 mb-2">已完成任务 · 打回返工</h3>
        <p class="text-sm text-slate-700 m-0 mb-4">
          将任务重新置为「已打回」，返工轮次 +1，员工需点击「接受」后继续处理。默认会<strong>撤销</strong>最近一次审核产生的工时记录并扣回当时奖励的 5 分（不低于 0），再次审核通过会<strong>重新入账</strong>并产生新的「记录时间」。若希望<strong>不撤销原工时记录、记录时间也不变</strong>（不另增一条记录），可勾选下面对应项；<strong>入账小时数</strong>仍随工时协商/审核通过时的约定更新，打回不会锁死旧值。若仅需改已入账数值而不走返工，可前往「工时记录」申请调整工时。
        </p>
        <div class="flex flex-wrap gap-2">
          <el-button type="warning" size="large" @click="openSendBack">打回返工</el-button>
          <el-button type="primary" plain size="large" @click="router.push('/admin/work-hours/records')">
            前往工时记录申请调整
          </el-button>
        </div>
      </div>
    </template>
    <el-empty v-else description="任务不存在" />

    <el-dialog v-model="sendBackOpen" title="打回任务" width="640px" destroy-on-close>
      <el-form label-position="top">
        <el-form-item label="打回说明（支持 HTML，可直接粘贴富文本）" required>
          <el-input v-model="sendBackForm.reason" type="textarea" :rows="8" placeholder="请说明需要补充或修改的内容" />
        </el-form-item>
        <el-form-item label="返工截止（可选）">
          <el-date-picker
            v-model="sendBackForm.reworkDeadline"
            type="datetime"
            placeholder="不填则默认约 7 天后"
            value-format="YYYY-MM-DD HH:mm:ss"
            class="!w-full"
          />
        </el-form-item>
        <el-form-item v-if="task?.status === 'COMPLETED'" label="">
          <el-checkbox v-model="sendBackForm.preserveExistingWorklog">
            仅保持原「记录时间」（不撤销记录；再次通过不另增一条；入账小时数以工时协商/审核约定为准，可更新）
          </el-checkbox>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="sendBackOpen = false">取消</el-button>
        <el-button type="primary" :loading="sendBackLoading" @click="submitSendBack">确定打回</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="denyReworkFromRejectOpen" title="拒绝：任务回到已打回" width="640px" destroy-on-close>
      <p class="text-sm text-slate-600 m-0 mb-3">员工「不接受打回」的申请将不予采纳，任务仍保持为「已打回」。请选择打回说明。</p>
      <el-form label-position="top">
        <el-form-item label="">
          <el-checkbox v-model="denyReworkForm.useSame">按上次打回说明（不修改内容）</el-checkbox>
        </el-form-item>
        <el-form-item v-show="!denyReworkForm.useSame" label="新的打回说明（支持多行/粘贴 HTML）" required>
          <el-input v-model="denyReworkForm.newHtml" type="textarea" :rows="8" placeholder="与「打回任务」中说明要求一致" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="denyReworkFromRejectOpen = false">取消</el-button>
        <el-button type="primary" :loading="employeeRejectLoading" @click="submitDenyReworkFromReject">确定</el-button>
      </template>
    </el-dialog>

    <el-image-viewer
      v-if="imagePreviewVisible"
      :url-list="imagePreviewUrls"
      :initial-index="imagePreviewInitialIndex"
      teleported
      @close="imagePreviewVisible = false"
    />
  </div>
</template>

<style scoped>
.wh-rich-html :deep(img) {
  max-width: 100%;
  height: auto;
  border-radius: 8px;
  cursor: zoom-in;
}
.wh-rich-html :deep(p) {
  margin: 0.5em 0;
  line-height: 1.6;
}
</style>
