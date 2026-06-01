<script setup lang="ts">
import { computed, ref, watch, onMounted, onBeforeUnmount, nextTick } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { QuillEditor } from '@vueup/vue-quill'
import '@vueup/vue-quill/dist/vue-quill.snow.css'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Document, Download, Picture, CircleClose } from '@element-plus/icons-vue'
import * as tasksApi from '@/api/tasks'
import type { Task, TaskAttachmentVo } from '@/api/tasks'
import { uploadFile } from '@/api/files'
import { useTaskDetailPoll } from '@/composables/useTaskDetailPoll'
import { useAuthStore } from '@/stores/auth'
import { useDisplaySettingsStore } from '@/stores/displaySettings'
import { useNotificationStore } from '@/stores/notification'
import { useTaskRemain } from '@/composables/useTaskRemain'
import {
  extOf,
  isImageName,
  isPdfName,
  isVideoName,
  resolveFileUrl,
  triggerFileDownload,
} from '@/utils/fileUrl'
import { taskStatusLabel, taskStatusTagProps } from '@/utils/taskStatus'
import TaskDeliveryFlowPanel from '@/components/task/TaskDeliveryFlowPanel.vue'

// Rich text image preview
const imagePreviewVisible = ref(false)
const imagePreviewUrls = ref<string[]>([])
const imagePreviewInitialIndex = ref(0)

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const displaySettings = useDisplaySettingsStore()
const notificationStore = useNotificationStore()

const taskId = computed(() => Number(route.params.id))
const loading = ref(true)
const task = ref<Task | null>(null)

const rejectHtml = ref('')
const showReject = ref(false)
/** assign: 待接受阶段 | sendback: 已打回后申请驳回 */
const rejectMode = ref<'assign' | 'sendback'>('assign')

const uploading = ref(false)
const deliveryHtml = ref('')
const fileInputRef = ref<HTMLInputElement | null>(null)

const inProgress = computed(() => task.value?.status === 'IN_PROGRESS')
/** 进行中 / 已打回：拉取剩余时间与 15 分钟内提醒（与服务端截止逻辑一致） */
const remainEnabled = computed(
  () => task.value?.status === 'IN_PROGRESS' || task.value?.status === 'SENT_BACK'
)
const taskIdRef = computed(() => (Number.isFinite(taskId.value) ? taskId.value : undefined))
/** 与后端 remain 一致：已打回时取提交截止与返工截止中较晚者 */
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

/** 进行中/打回且未达延期上限、无在审申请时，可在提交截止旁申请延期 */
const showDelayApply = computed(() => {
  const t = task.value
  if (!t) return false
  if (t.status !== 'IN_PROGRESS' && t.status !== 'SENT_BACK') return false
  if ((t.delayCount ?? 0) >= 2) return false
  if (t.pendingDelayMinutes != null) return false
  return true
})

function fmtStdHour(v: Task['stdWorkHour'] | null | undefined) {
  if (v === undefined || v === null || v === '') return '—'
  return `${v} 小时`
}

function fmtHourSimple(v: Task['negotiationBaselineHours'] | Task['initialWorkHours'] | null | undefined) {
  if (v === undefined || v === null || v === '') return '—'
  return `${v} 小时`
}

function fmtDateTime(s?: string | null) {
  if (!s) return '—'
  return s.replace('T', ' ').replace(/\.\d+$/, '').trim()
}

function downloadAttachment(row: TaskAttachmentVo) {
  triggerFileDownload(row.url || '', row.originalName || 'download', row.objectKey)
}

function taskPollSignature(t: Task | null) {
  if (!t) return ''
  return JSON.stringify({
    status: t.status,
    timeline: t.timeline,
    pendingTerm: t.pendingTerminationRequest?.id,
    pendingDelayMinutes: t.pendingDelayMinutes,
    delayCount: t.delayCount,
    submitDeadline: t.submitDeadline,
    reworkDeadline: t.reworkDeadline,
    reworkRound: t.reworkRound,
    draftTaskAttachments: t.draftTaskAttachments,
    updatedAt: t.updatedAt,
  })
}

const pollEnabled = computed(() => !!task.value && !loading.value && !!auth.user?.id)

async function pollMerge() {
  if (!auth.user?.id || !Number.isFinite(taskId.value)) return
  try {
    const t = await tasksApi.getTaskByIdForAssignee(taskId.value, auth.user.id)
    if (!task.value) {
      task.value = t
      return
    }
    if (taskPollSignature(task.value) === taskPollSignature(t)) return
    const preserveEditor = inProgress.value && hasMeaningfulDeliveryText(deliveryHtml.value)
    task.value = t
    if (!preserveEditor && t.status !== 'IN_PROGRESS') {
      deliveryHtml.value = ''
    }
  } catch {
    /* 忽略轮询错误 */
  }
}

useTaskDetailPoll(pollMerge, pollEnabled, 4500)

function openDeliverFilePicker() {
  fileInputRef.value?.click()
}

async function onDeliverFilesSelected(ev: Event) {
  const input = ev.target as HTMLInputElement
  const files = input.files
  if (!files?.length) return
  uploading.value = true
  try {
    for (const file of Array.from(files)) {
      const { hash } = await uploadFile(file)
      const fileType = file.type.startsWith('video/') ? 'VIDEO' : 'FILE'
      await tasksApi.attachTask(taskId.value, {
        hash,
        fileType,
        originalName: file.name,
        size: file.size,
      })
    }
    ElMessage.success('附件已加入本次交付（提交审核时一并送审）')
    await load({ keepScroll: true })
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '上传失败')
  } finally {
    uploading.value = false
    input.value = ''
  }
}

async function removeDraftAttachment(f: TaskAttachmentVo) {
  if (f.id == null) return
  try {
    await tasksApi.deleteTaskDraftAttachment(taskId.value, f.id)
    ElMessage.success('已移除附件')
    await load({ keepScroll: true })
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '移除失败')
  }
}

async function load(opts?: { keepScroll?: boolean; hydrateDelivery?: boolean }) {
  if (!auth.user?.id) return
  const scrollY = opts?.keepScroll ? window.scrollY : undefined
  loading.value = true
  try {
    task.value = await tasksApi.getTaskByIdForAssignee(taskId.value, auth.user.id)
    if (opts?.hydrateDelivery && task.value?.deliveryContent) {
      deliveryHtml.value = task.value.deliveryContent
    }
    try {
      await tasksApi.markTaskNotificationsRead(taskId.value)
      await notificationStore.refreshUnreadCount()
      notificationStore.bumpNotificationListRefresh()
    } catch {
      /* ignore */
    }
  } catch {
    task.value = null
    ElMessage.error('无法加载任务')
  } finally {
    loading.value = false
    if (scrollY !== undefined) {
      await nextTick()
      requestAnimationFrame(() => window.scrollTo(0, scrollY))
    }
  }
}

function openRejectAssign() {
  rejectMode.value = 'assign'
  rejectHtml.value = ''
  showReject.value = true
}

function openRejectFromSendBack() {
  rejectMode.value = 'sendback'
  rejectHtml.value = ''
  showReject.value = true
}

function hasMeaningfulDeliveryText(html: string) {
  if (!html || !html.trim()) return false
  const t = html.replace(/<[^>]+>/g, ' ').replace(/&nbsp;/g, ' ').replace(/\s+/g, ' ').trim()
  return t.length > 0
}

watch(
  () => route.params.id,
  () => {
    deliveryHtml.value = ''
    void load()
  },
  { immediate: true }
)

function fmtSec(s: number | null) {
  if (s == null) return '—'
  const h = Math.floor(s / 3600)
  const m = Math.floor((s % 3600) / 60)
  const sec = s % 60
  return `${h}时${m}分${sec}秒`
}

async function onAccept() {
  try {
    await tasksApi.acceptTask(taskId.value)
    ElMessage.success('已接受任务')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  }
}

async function onRejectSubmit() {
  const html = rejectHtml.value
  if (!html || html.trim() === '' || html === '<p><br></p>') {
    ElMessage.warning('请填写驳回原因')
    return
  }
  try {
    await tasksApi.rejectTask(taskId.value, html)
    ElMessage.success('已提交驳回')
    showReject.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  }
}

async function onDelayApply() {
  if (task.value?.pendingDelayMinutes != null) {
    ElMessage.warning('已有延期申请待审批')
    return
  }
  try {
    await tasksApi.delayTask(taskId.value)
    ElMessage.success('已提交延期申请，请等待管理员审批并设定延长时间')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  }
}

async function onResume() {
  try {
    await ElMessageBox.confirm(
      '确定继续按打回要求返工？开始返工后，管理员将无法再撤销本次打回。实际入账工时以审核通过及工时协商中心的约定为准。',
      '继续返工',
      { type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await tasksApi.resumeTask(taskId.value)
    deliveryHtml.value = ''
    ElMessage.success('已进入返工，可填写交付内容')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  }
}

async function onSubmit() {
  const html = deliveryHtml.value || ''
  if (!hasMeaningfulDeliveryText(html)) {
    ElMessage.warning('请填写交付说明后再提交')
    return
  }
  uploading.value = true
  try {
    await tasksApi.submitTask(taskId.value, html)
    deliveryHtml.value = ''
    ElMessage.success('已提交审核')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '提交失败')
    await load()
  } finally {
    uploading.value = false
  }
}

const termRespLoading = ref(false)
const termRejectOpen = ref(false)
const termRejectReason = ref('')

const pendingTerm = computed(() => task.value?.pendingTerminationRequest ?? null)

async function onTerminationApprove() {
  const p = pendingTerm.value
  if (!p) return
  const isDel = p.kind === 'DELETE'
  try {
    await ElMessageBox.confirm(
      isDel ? '确定同意删除？任务与关联数据将物理删除。' : '确定同意撤销？任务将标记为已取消。',
      isDel ? '确认删除' : '确认撤销',
      { type: 'warning' }
    )
  } catch {
    return
  }
  termRespLoading.value = true
  try {
    const res = await tasksApi.respondTerminationRequest(p.id, { approve: true })
    if (res.deleted) {
      ElMessage.success('已按您的同意删除任务')
      await notificationStore.refreshUnreadCount()
      notificationStore.bumpNotificationListRefresh()
      await router.push('/employee/my-tasks')
      return
    }
    ElMessage.success('已同意')
    await load()
    await notificationStore.refreshUnreadCount()
    notificationStore.bumpNotificationListRefresh()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  } finally {
    termRespLoading.value = false
  }
}

function openTerminationReject() {
  termRejectReason.value = ''
  termRejectOpen.value = true
}

async function submitTerminationReject() {
  const p = pendingTerm.value
  if (!p) return
  const reason = termRejectReason.value.trim()
  if (!reason) {
    ElMessage.warning('请填写拒绝原因')
    return
  }
  termRespLoading.value = true
  try {
    await tasksApi.respondTerminationRequest(p.id, { approve: false, reason })
    termRejectOpen.value = false
    ElMessage.success('已拒绝，任务保留')
    await load()
    await notificationStore.refreshUnreadCount()
    notificationStore.bumpNotificationListRefresh()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  } finally {
    termRespLoading.value = false
  }
}

const withdrawing = ref(false)
async function onWithdrawSubmission() {
  try {
    await ElMessageBox.confirm(
      '确认撤回本次提交？待审核记录与管理员通知将撤销，您可修改交付内容后重新提交。',
      '撤回审核',
      { type: 'warning' }
    )
  } catch {
    return
  }
  withdrawing.value = true
  try {
    await tasksApi.withdrawTaskSubmission(taskId.value)
    ElMessage.success('已撤回，可继续修改并重新提交')
    await load({ keepScroll: true, hydrateDelivery: true })
    await notificationStore.refreshUnreadCount()
    notificationStore.bumpNotificationListRefresh()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '撤回失败')
    await load()
  } finally {
    withdrawing.value = false
  }
}

function back() {
  router.push('/employee/my-tasks')
}

// Rich text image preview handling
function handleRichTextImageClick(e: MouseEvent) {
  const target = e.target as HTMLElement
  if (target.tagName === 'IMG') {
    const img = target as HTMLImageElement
    const src = img.src
    if (src) {
      // Collect all images from rich text areas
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

function richTextClickHandler(e: MouseEvent) {
  const target = e.target as HTMLElement
  if (target.closest('.wh-rich-html')) {
    handleRichTextImageClick(e)
  }
}

onMounted(() => {
  document.addEventListener('click', richTextClickHandler)
})

onBeforeUnmount(() => {
  document.removeEventListener('click', richTextClickHandler)
})
</script>

<template>
  <div class="task-detail-page max-w-5xl space-y-6">
    <div class="wh-card task-detail-hero p-6 border border-slate-200/90 shadow-sm bg-gradient-to-br from-white via-slate-50/80 to-emerald-50/30">
      <div class="flex flex-wrap items-center justify-between gap-4 mb-2">
        <div>
          <h2 class="text-xl font-semibold text-[#0f172a] tracking-tight">任务详情</h2>
          <p class="text-sm text-slate-500 mt-1 m-0">查看项目说明、附件，并按流程接受 / 提交任务。</p>
        </div>
        <el-button @click="back">返回我的任务</el-button>
      </div>
    </div>

    <el-skeleton v-if="loading" :rows="8" animated />
    <template v-else-if="task">
      <div class="wh-card p-6 border border-slate-200/90 shadow-sm">
        <el-descriptions :column="2" border>
          <el-descriptions-item label="我的序号">
            {{ task.employeeTaskSeq ?? '—' }}
            <span class="text-xs text-slate-400 ml-2">您名下任务累计编号，非系统内部 id</span>
          </el-descriptions-item>
          <el-descriptions-item label="任务标题" :span="1">
            <span class="font-medium text-[#0f172a]">{{ task.title }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag v-bind="taskStatusTagProps(task.status, displaySettings.taskStatusUi)">
              {{ taskStatusLabel(task.status) }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="项目名称">{{ task.projectName ?? '—' }}</el-descriptions-item>
          <el-descriptions-item label="初次工时（分配时）" :span="2">
            <div class="flex items-center gap-2 flex-wrap">
              <span>{{ fmtStdHour(task.stdWorkHour) }}</span>
              <span class="text-xs text-slate-400">任务下发时从项目锁定的工时；实际入账以审核通过与工时协商约定为准。</span>
            </div>
          </el-descriptions-item>
          <el-descriptions-item label="当前约定工时（协商后）">
            {{ fmtHourSimple(task.negotiationBaselineHours) }}
          </el-descriptions-item>
          <el-descriptions-item label="项目最后完成工时（实际结算）">
            {{ fmtHourSimple(task.projectSettlementWorkHours) }}
          </el-descriptions-item>
          <el-descriptions-item label="提交截止">
            <div class="flex flex-wrap items-center gap-3">
              <span class="font-medium text-slate-800">{{ fmtDateTime(task.submitDeadline) }}</span>
              <el-tooltip
                v-if="showDelayApply"
                content="提交延期申请（最多成功 2 次），延长分钟数由管理员审批时确定"
                placement="top"
              >
                <el-button type="warning" plain size="small" :disabled="uploading" @click="onDelayApply">
                  申请延期
                </el-button>
              </el-tooltip>
            </div>
          </el-descriptions-item>
          <el-descriptions-item v-if="showSeparateReworkDeadline" label="返工截止">{{
            fmtDateTime(task.reworkDeadline)
          }}</el-descriptions-item>
          <el-descriptions-item label="返工轮次（管理员打回）" :span="2">
            <div class="flex items-center gap-2 flex-wrap">
              <span>{{ task.reworkRound ?? 0 }}</span>
              <span class="text-xs text-slate-400">每打回累计 +1，用于核定是否记返工段工时</span>
            </div>
          </el-descriptions-item>
          <el-descriptions-item label="延期已用次数">
            <div class="flex items-center gap-2 flex-wrap">
              <span>{{ task.delayCount ?? 0 }} / 2</span>
              <span class="text-xs text-slate-400">共 2 次；在「提交截止」旁点击「申请延期」，时长由管理员审批时设定</span>
            </div>
          </el-descriptions-item>
          <el-descriptions-item label="我发起的「不接受」次数">
            {{ task.rejectApplyCount ?? 0 }}
          </el-descriptions-item>
        </el-descriptions>

        <el-alert
          v-if="pendingTerm"
          type="warning"
          show-icon
          class="mt-4"
          :closable="false"
        >
          <template #title>
            <span>管理员{{
              pendingTerm.kind === 'DELETE' ? '申请删除' : '申请撤销'
            }}本任务，请您同意或拒绝</span>
          </template>
          <div class="text-sm space-y-3">
            <div>
              <span class="text-slate-500">申请理由</span>
              <div
                class="wh-rich-html mt-1 rounded border border-amber-100 bg-white/80 p-2 text-slate-800"
                v-html="pendingTerm.adminReason || '—'"
              />
            </div>
            <div class="flex flex-wrap gap-2">
              <el-button type="success" :loading="termRespLoading" @click="onTerminationApprove">同意</el-button>
              <el-button type="danger" plain :loading="termRespLoading" @click="openTerminationReject"
                >拒绝</el-button
              >
            </div>
          </div>
        </el-alert>

        <el-alert
          v-if="task.status === 'EXPIRED'"
          type="error"
          show-icon
          class="mt-4"
          title="任务已过期"
          description="截止前未完成提交，且当时没有在审中的延期申请；本任务不记录工时。如有疑问请联系管理员。"
        />

        <el-alert
          v-if="(task.status === 'IN_PROGRESS' || task.status === 'SENT_BACK') && task.pendingDelayMinutes != null"
          type="info"
          show-icon
          class="mt-4"
          :title="
            task.pendingDelayMinutes === 0
              ? '延期申请已提交，待管理员审批并设定延长时间'
              : `已申请延长截止 ${task.pendingDelayMinutes} 分钟，待管理员审批`
          "
        />

        <el-alert
          v-if="remainEnabled && warn15Min"
          type="warning"
          show-icon
          class="mt-4"
          title="距离截止不足 15 分钟，请尽快提交。"
        />

        <div v-if="remainEnabled" class="mt-4 text-sm text-slate-600">
          距离提交截止剩余：
          <span class="font-mono font-semibold text-amber-700">{{ fmtSec(secondsToDeadline) }}</span>
        </div>
      </div>

      <div class="wh-card p-6 border border-slate-200/90 shadow-sm">
        <h3 class="text-base font-semibold text-[#0f172a] mb-3 flex items-center gap-2">
          <span class="inline-block w-1 h-5 rounded-full bg-[#10b981]" />
          项目说明（富文本）
        </h3>
        <template v-if="task.projectContent && task.projectContent.trim()">
          <div class="wh-rich-html ql-snow rounded-xl border border-slate-100 bg-white p-4" v-html="task.projectContent" />
        </template>
        <el-empty v-else description="管理员未填写项目详细说明" :image-size="72" />
      </div>

      <div v-if="task.projectNoFilesConfirmed" class="wh-card p-4 border border-amber-100 bg-amber-50/50">
        <el-alert
          type="info"
          show-icon
          :closable="false"
          title="管理员已确认本项目无附件"
          description="若您仍看不到下方项目附件列表，属于项目配置如此，无需反复确认上传。"
        />
      </div>

      <div class="wh-card p-6 border border-slate-200/90 shadow-sm">
        <h3 class="text-base font-semibold text-[#0f172a] mb-4 flex items-center gap-2">
          <el-icon class="text-indigo-500"><Document /></el-icon>
          项目附件
        </h3>
        <div v-if="(task.projectAttachments?.length || 0) > 0" class="space-y-6">
          <div
            v-for="f in task.projectAttachments"
            :key="`p-${f.id}-${f.fileHash}`"
            class="attachment-block rounded-xl border border-slate-100 bg-slate-50/50 p-4"
          >
            <div class="flex flex-wrap items-center justify-between gap-2 mb-3">
              <span class="text-sm font-medium text-slate-800">{{ f.originalName || '未命名文件' }}</span>
              <el-button type="primary" link :icon="Download" @click="downloadAttachment(f)">下载</el-button>
            </div>
            <div v-if="isImageName(f.originalName, f.contentType)" class="flex justify-center">
              <el-image
                :src="resolveFileUrl(f.url)"
                :preview-src-list="[resolveFileUrl(f.url)]"
                fit="contain"
                class="max-h-80 rounded-lg border border-slate-200 cursor-zoom-in"
              />
            </div>
            <video
              v-else-if="isVideoName(f.originalName, f.contentType)"
              class="w-full max-w-2xl rounded-lg bg-black mt-2"
              controls
              preload="metadata"
              :src="resolveFileUrl(f.url)"
            />
            <iframe
              v-else-if="isPdfName(f.originalName, f.contentType)"
              class="w-full h-[28rem] rounded-lg border border-slate-200 bg-slate-100"
              :src="resolveFileUrl(f.url)"
            />
            <div v-else class="text-sm text-slate-500 flex items-center gap-2">
              <el-icon><Document /></el-icon>
              该类型（.{{ extOf(f.originalName) || '?' }}）请使用下载后本地打开；Word 等Office文档可另存为 PDF 后上传以便在线预览。
            </div>
          </div>
        </div>
        <el-empty v-else description="无项目级附件" :image-size="64" />
      </div>

      <TaskDeliveryFlowPanel :timeline="task.timeline" :task="task" mode="employee" />

      <div
        v-if="task.status === 'PENDING_REVIEW'"
        class="wh-card p-6 border border-amber-100 bg-amber-50/40 shadow-sm"
      >
        <h3 class="text-base font-semibold text-amber-950 m-0 mb-2">待管理员审核</h3>
        <p class="text-sm text-amber-900/90 m-0 mb-4">
          已提交审核，管理员处理前您可撤回本次提交；撤回后不会留下本次「提交审核」的时间线记录，也不会再给管理员发送待审通知。
        </p>
        <el-button type="warning" :loading="withdrawing" @click="onWithdrawSubmission">撤回提交，继续修改</el-button>
      </div>

      <div
        v-if="task.status === 'SENT_BACK'"
        class="wh-card p-6 border border-amber-100 bg-amber-50/30 shadow-sm"
      >
        <h3 class="text-base font-semibold text-amber-900 mb-2">任务已打回</h3>
        <p class="text-sm text-amber-900/90 m-0 mb-4">
          请先在下方记录中查看打回说明。此处<strong>与「待接受新任务」无关</strong>：「继续返工」表示您接受本次打回安排、进入进行中以便重新填写并提交；一旦点击，管理员将<strong>无法从系统里撤销</strong>本次打回。「驳回」可向管理员申请不接受当前打回（需审批）；提交后任务为「驳回审批中」。若管理员<strong>不同意</strong>该申请，任务仍<strong>保持为已打回</strong>（不会自动变为进行中）；若<strong>同意</strong>，任务将恢复至本次打回之前的状态。
        </p>
        <div class="flex flex-wrap gap-2">
          <el-button type="primary" @click="onResume">继续返工</el-button>
          <el-button type="danger" plain @click="openRejectFromSendBack">驳回</el-button>
        </div>
      </div>

      <div v-if="inProgress" class="wh-card p-6 border border-blue-100/80 bg-gradient-to-br from-white to-slate-50/90 shadow-sm">
        <h3 class="text-base font-semibold text-[#0f172a] mb-2 flex items-center gap-2">
          <el-icon class="text-blue-500"><Picture /></el-icon>
          本次交付（未提交前可修改）
        </h3>
        <p class="text-xs text-slate-500 mb-4 m-0">
          请用富文本说明完成情况（可插入图片等）。可同时多选上传任意格式附件（含 Office、PDF、图片、音视频、zip/rar
          等压缩包等）；未提交前可预览或移除，提交后与说明一并送管理员审阅。
        </p>
        <input ref="fileInputRef" type="file" class="hidden" multiple @change="onDeliverFilesSelected" />
        <div class="flex flex-wrap gap-2 mb-4">
          <el-button :disabled="uploading" @click="openDeliverFilePicker">选择附件（可多选）</el-button>
        </div>
        <div
          v-if="(task.draftTaskAttachments?.length || 0) > 0"
          class="space-y-4 mb-4 rounded-xl border border-slate-100 bg-slate-50/60 p-4"
        >
          <div class="text-sm font-medium text-slate-700">待提交的附件</div>
          <div
            v-for="f in task.draftTaskAttachments"
            :key="'d-' + f.id + '-' + f.fileHash"
            class="rounded-xl border border-slate-100 bg-white p-3"
          >
            <div class="flex flex-wrap items-center justify-between gap-2 mb-2">
              <span class="text-sm font-medium text-slate-800">{{ f.originalName || '未命名' }}</span>
              <div class="flex items-center gap-1">
                <el-button type="primary" link :icon="Download" @click="downloadAttachment(f)">下载</el-button>
                <el-button type="danger" link :icon="CircleClose" @click="removeDraftAttachment(f)">移除</el-button>
              </div>
            </div>
            <div v-if="isImageName(f.originalName, f.contentType)" class="flex justify-center">
              <el-image
                :src="resolveFileUrl(f.url)"
                :preview-src-list="[resolveFileUrl(f.url)]"
                fit="contain"
                class="max-h-64 rounded-lg border border-slate-200 cursor-zoom-in"
              />
            </div>
            <video
              v-else-if="isVideoName(f.originalName, f.contentType)"
              class="w-full max-w-xl rounded-lg bg-black"
              controls
              preload="metadata"
              :src="resolveFileUrl(f.url)"
            />
            <iframe
              v-else-if="isPdfName(f.originalName, f.contentType)"
              class="w-full h-56 rounded-lg border border-slate-200 bg-slate-100"
              :src="resolveFileUrl(f.url)"
            />
            <div v-else class="text-xs text-slate-500 flex items-center gap-1">
              <el-icon><Document /></el-icon>
              .{{ extOf(f.originalName) || '?' }} 提交前可下载预览；Word 等请在本地打开。
            </div>
          </div>
        </div>
        <div class="deliver-quill-host block w-full min-w-0 mb-4">
          <QuillEditor
            v-model:content="deliveryHtml"
            content-type="html"
            theme="snow"
            class="wh-quill bg-white rounded-lg border border-slate-200 min-h-[220px]"
          />
        </div>
        <el-button type="primary" :loading="uploading" @click="onSubmit">提交审核</el-button>
      </div>

      <div v-if="task.status === 'PENDING_ACCEPT'" class="wh-card p-6 flex flex-wrap gap-2">
        <el-button type="primary" @click="onAccept">接受</el-button>
        <el-button type="danger" @click="openRejectAssign">驳回</el-button>
      </div>
    </template>
    <el-empty v-else description="任务不存在" />

    <el-dialog
      v-model="showReject"
      :title="rejectMode === 'sendback' ? '申请驳回（打回后）' : '驳回任务'"
      width="640px"
      destroy-on-close
    >
      <div class="reject-quill-host block w-full min-w-0">
        <QuillEditor
          v-model:content="rejectHtml"
          content-type="html"
          theme="snow"
          class="wh-quill bg-white rounded-lg border border-slate-200 min-h-[200px]"
        />
      </div>
      <template #footer>
        <el-button @click="showReject = false">取消</el-button>
        <el-button type="primary" @click="onRejectSubmit">提交驳回</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="termRejectOpen" title="拒绝该申请" width="520px" destroy-on-close>
      <p class="text-sm text-slate-600 m-0 mb-2">请说明拒绝原因（将写入任务时间线并通知管理员）。</p>
      <el-input v-model="termRejectReason" type="textarea" :rows="6" placeholder="拒绝原因" />
      <template #footer>
        <el-button @click="termRejectOpen = false">取消</el-button>
        <el-button type="primary" :loading="termRespLoading" @click="submitTerminationReject">提交</el-button>
      </template>
    </el-dialog>

    <!-- Rich Text Image Preview -->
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
.wh-rich-html :deep(img:hover) {
  opacity: 0.9;
}
.wh-rich-html :deep(p) {
  margin: 0.5em 0;
  line-height: 1.6;
}
.wh-rich-html :deep(a) {
  color: #2563eb;
}
.reject-quill-host :deep(.ql-toolbar.ql-snow),
.reject-quill-host :deep(.ql-container.ql-snow),
.deliver-quill-host :deep(.ql-toolbar.ql-snow),
.deliver-quill-host :deep(.ql-container.ql-snow) {
  display: block !important;
  float: none !important;
  width: 100% !important;
  box-sizing: border-box;
}
</style>
