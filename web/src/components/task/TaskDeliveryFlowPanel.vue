<script setup lang="ts">
import { computed } from 'vue'
import { Document, Download } from '@element-plus/icons-vue'
import type { TaskAttachmentVo, TaskTimelineEvent } from '@/api/tasks'
import {
  extOf,
  isImageName,
  isPdfName,
  isVideoName,
  resolveFileUrl,
  triggerFileDownload,
} from '@/utils/fileUrl'

const props = defineProps<{
  /** 接口返回的 timeline；可为空（老数据走 task 字段拼接） */
  timeline?: TaskTimelineEvent[] | null
  /** 用于老数据回退 */
  task?: {
    status?: string
    createdAt?: string | null
    /** 任务下发/改派时间（优先于 createdAt 展示） */
    assignedAt?: string | null
    startTime?: string | null
    deliveryContent?: string | null
    rejectReason?: string | null
    reworkRound?: number | null
    updatedAt?: string | null
  }
  mode?: 'admin' | 'employee'
}>()

function fmtTime(s?: string | null) {
  if (!s) return '—'
  return String(s).replace('T', ' ').replace(/\.\d+$/, '').slice(0, 19)
}

function downloadAttachment(row: TaskAttachmentVo) {
  triggerFileDownload(row.url || '', row.originalName || 'download', row.objectKey)
}

function eventTime(ev: TaskTimelineEvent): number {
  if (!ev.createdAt) return 0
  const n = new Date(String(ev.createdAt).replace(' ', 'T')).getTime()
  return Number.isNaN(n) ? 0 : n
}

function sortByTime(list: TaskTimelineEvent[]): TaskTimelineEvent[] {
  return [...list].sort((a, b) => {
    const d = eventTime(a) - eventTime(b)
    if (d !== 0) return d
    return (a.id ?? 0) - (b.id ?? 0)
  })
}

/** 无 TASK_ASSIGNED 事件时，用任务下发时间（assigned_at）补「下发」节点，避免误用项目时间 */
function assignFallbackAt(task: NonNullable<typeof props.task>) {
  return task.assignedAt || task.createdAt
}

/** 旧数据无时间线时，用任务下发时间补「下发」节点 */
function injectTaskAssignedIfMissing(events: TaskTimelineEvent[]): TaskTimelineEvent[] {
  const t = props.task
  const at = t ? assignFallbackAt(t) : null
  if (!at) return events
  if (events.some((e) => e.eventType === 'TASK_ASSIGNED')) return events
  return [
    {
      id: -8001,
      eventType: 'TASK_ASSIGNED',
      contentHtml: '<p>管理员已下发任务（按任务下发时间补全记录）。</p>',
      reworkRound: 0,
      createdAt: at,
      attachments: [],
    },
    ...events,
  ]
}

/** 修补：仅有打回记录但缺少任何「提交」事件时，用当前待审的交付正文补一条（兼容旧数据） */
function injectMissingSubmitIfNeeded(base: TaskTimelineEvent[]): TaskTimelineEvent[] {
  const t = props.task
  if (!t?.deliveryContent?.trim() || t.status !== 'PENDING_REVIEW') {
    return base
  }
  if (base.some((e) => e.eventType === 'DELIVERY_SUBMIT')) {
    return base
  }
  const firstAt = base[0]?.createdAt
  let injectAt: string | null | undefined = firstAt
  if (firstAt) {
    const d = new Date(String(firstAt).replace(' ', 'T'))
    if (!Number.isNaN(d.getTime())) {
      d.setSeconds(d.getSeconds() - 1)
      injectAt = d.toISOString().slice(0, 19).replace('T', ' ')
    }
  } else {
    injectAt = t.updatedAt
  }
  return [
    {
      id: -9100,
      eventType: 'DELIVERY_SUBMIT',
      contentHtml: t.deliveryContent,
      reworkRound: t.reworkRound ?? 0,
      createdAt: injectAt ?? null,
      attachments: [],
    },
    ...base,
  ]
}

const mergedTimeline = computed((): TaskTimelineEvent[] => {
  const raw = props.timeline
  if (raw && raw.length > 0) {
    const mapped = raw.map((e) => ({
      ...e,
      attachments: e.attachments ?? [],
      createdAt: e.createdAt,
    }))
    return sortByTime(injectTaskAssignedIfMissing(injectMissingSubmitIfNeeded(mapped)))
  }
  const t = props.task
  if (!t) return []
  const legacy: TaskTimelineEvent[] = []
  const assignAt = assignFallbackAt(t)
  if (assignAt) {
    legacy.push({
      id: -10,
      eventType: 'TASK_ASSIGNED',
      contentHtml: '<p>管理员已下发任务（历史数据由任务下发时间补全）。</p>',
      reworkRound: 0,
      createdAt: assignAt,
      attachments: [],
    })
  }
  if (
    t.startTime &&
    t.status &&
    !['PENDING_ACCEPT', 'REJECT_PENDING'].includes(t.status) &&
    !legacy.some((e) => e.eventType === 'EMPLOYEE_ACCEPT')
  ) {
    legacy.push({
      id: -11,
      eventType: 'EMPLOYEE_ACCEPT',
      contentHtml: '<p>员工已接受任务（历史数据由开始时间补全）。</p>',
      reworkRound: t.reworkRound ?? 0,
      createdAt: t.startTime,
      attachments: [],
    })
  }
  if (t.deliveryContent && String(t.deliveryContent).trim()) {
    legacy.push({
      id: -1,
      eventType: 'DELIVERY_SUBMIT',
      contentHtml: t.deliveryContent,
      reworkRound: t.reworkRound ?? 0,
      createdAt: t.updatedAt,
      attachments: [],
    })
  }
  if (t.rejectReason && String(t.rejectReason).trim() && (t.reworkRound ?? 0) > 0) {
    legacy.push({
      id: -2,
      eventType: 'ADMIN_SEND_BACK',
      contentHtml: t.rejectReason,
      reworkRound: t.reworkRound ?? 0,
      createdAt: t.updatedAt,
      attachments: [],
    })
  }
  return sortByTime(legacy)
})

const flowSteps = computed(() => {
  let submitN = 0
  let backN = 0
  let rejN = 0
  const steps: { title: string; sub: string; kind: string }[] = []
  for (const ev of mergedTimeline.value) {
    const sub = fmtTime(ev.createdAt)
    switch (ev.eventType) {
      case 'TASK_ASSIGNED':
        steps.push({ title: '任务下发', sub, kind: 'assigned' })
        break
      case 'EMPLOYEE_ACCEPT':
        steps.push({ title: '员工接受任务', sub, kind: 'accept' })
        break
      case 'EMPLOYEE_REJECT_ASSIGN':
        rejN++
        steps.push({ title: `第 ${rejN} 次申请驳回`, sub, kind: 'rej' })
        break
      case 'DELIVERY_SUBMIT':
        submitN++
        steps.push({
          title: `第 ${submitN} 次提交审核`,
          sub,
          kind: 'submit',
        })
        break
      case 'ADMIN_SEND_BACK':
        backN++
        steps.push({
          title: `第 ${backN} 次管理员打回`,
          sub,
          kind: 'back',
        })
        break
      case 'ADMIN_UNDO_SEND_BACK':
        steps.push({ title: '管理员：撤销打回', sub, kind: 'undoBack' })
        break
      case 'ADMIN_AGREE_REFUSE_REWORK':
      case 'ADMIN_AGREE_EMPLOYEE_REFUSE_REWORK':
        steps.push({ title: '管理员：同意不打回，恢复打回前', sub, kind: 'agreeRefuse' })
        break
      case 'ADMIN_APPROVE':
        steps.push({ title: '审核通过（已完成）', sub, kind: 'ok' })
        break
      case 'EMPLOYEE_RESUME':
        steps.push({ title: '员工继续返工', sub, kind: 'resume' })
        break
      case 'ADMIN_DENY_EMPLOYEE_REJECT':
        steps.push({ title: '管理员：继续执行打回安排', sub, kind: 'denyRej' })
        break
      case 'WORKHOUR_NEGOTIATION_SETTLED':
        steps.push({ title: '工时协商生效', sub, kind: 'negotiation' })
        break
      case 'ADMIN_TERMINATION_REQUEST':
        steps.push({ title: '申请撤销/删除（待审）', sub, kind: 'termReq' })
        break
      case 'EMPLOYEE_TERMINATION_DECISION':
        steps.push({ title: '负责人：撤销/删除审批', sub, kind: 'termRes' })
        break
      default:
        break
    }
  }
  return steps
})

/** Element Plus Steps：active 等于步骤条长度时表示全部完成 */
const stepActive = computed(() => {
  const n = flowSteps.value.length
  if (n <= 0) return 0
  if (props.task?.status === 'COMPLETED') return n
  return n - 1
})

function cardTitle(ev: TaskTimelineEvent, idx: number) {
  const types = mergedTimeline.value
  let sn = 0
  let bn = 0
  let rn = 0
  for (let i = 0; i <= idx; i++) {
    const e = types[i]
    if (!e) continue
    if (e.eventType === 'DELIVERY_SUBMIT') sn++
    if (e.eventType === 'ADMIN_SEND_BACK') bn++
    if (e.eventType === 'EMPLOYEE_REJECT_ASSIGN') rn++
  }
  switch (ev.eventType) {
    case 'TASK_ASSIGNED':
      return '任务下发（待接受）'
    case 'EMPLOYEE_ACCEPT':
      return '接受任务'
    case 'EMPLOYEE_REJECT_ASSIGN':
      return `第 ${rn} 次申请驳回（待管理员审批）`
    case 'DELIVERY_SUBMIT':
      return `第 ${sn} 次交付提交`
    case 'ADMIN_SEND_BACK':
      return `第 ${bn} 次打回说明（管理员）`
    case 'ADMIN_UNDO_SEND_BACK':
      return '撤销打回（管理员）'
    case 'ADMIN_AGREE_REFUSE_REWORK':
    case 'ADMIN_AGREE_EMPLOYEE_REFUSE_REWORK':
      return '同意：恢复至打回前'
    case 'ADMIN_APPROVE':
      return '审核通过'
    case 'EMPLOYEE_RESUME':
      return '继续返工'
    case 'ADMIN_DENY_EMPLOYEE_REJECT':
      return '管理员未同意「不接受」申请'
    case 'WORKHOUR_NEGOTIATION_SETTLED':
      return '工时协商已生效'
    case 'ADMIN_TERMINATION_REQUEST':
      return '管理员：申请撤销或删除'
    case 'EMPLOYEE_TERMINATION_DECISION':
      return '负责人对撤销/删除的处理'
    default:
      return ev.eventType
  }
}

function cardClass(kind: string) {
  switch (kind) {
    case 'TASK_ASSIGNED':
      return 'border-slate-200 bg-slate-50/50'
    case 'EMPLOYEE_ACCEPT':
      return 'border-emerald-100 bg-emerald-50/35'
    case 'EMPLOYEE_REJECT_ASSIGN':
      return 'border-orange-100 bg-orange-50/35'
    case 'DELIVERY_SUBMIT':
      return 'border-indigo-100 bg-indigo-50/40'
    case 'ADMIN_SEND_BACK':
      return 'border-rose-100 bg-rose-50/35'
    case 'ADMIN_UNDO_SEND_BACK':
      return 'border-blue-100 bg-blue-50/35'
    case 'ADMIN_AGREE_REFUSE_REWORK':
    case 'ADMIN_AGREE_EMPLOYEE_REFUSE_REWORK':
      return 'border-blue-100 bg-blue-50/35'
    case 'ADMIN_APPROVE':
      return 'border-emerald-100 bg-emerald-50/40'
    case 'EMPLOYEE_RESUME':
      return 'border-amber-100 bg-amber-50/35'
    case 'ADMIN_DENY_EMPLOYEE_REJECT':
      return 'border-blue-100 bg-blue-50/35'
    case 'WORKHOUR_NEGOTIATION_SETTLED':
      return 'border-violet-100 bg-violet-50/35'
    case 'ADMIN_TERMINATION_REQUEST':
      return 'border-amber-100 bg-amber-50/40'
    case 'EMPLOYEE_TERMINATION_DECISION':
      return 'border-emerald-100 bg-emerald-50/40'
    default:
      return 'border-slate-100 bg-slate-50/50'
  }
}

function timelineItemType(ev: TaskTimelineEvent) {
  if (ev.eventType === 'ADMIN_SEND_BACK') return 'danger'
  if (
    ev.eventType === 'ADMIN_UNDO_SEND_BACK' ||
    ev.eventType === 'ADMIN_AGREE_REFUSE_REWORK' ||
    ev.eventType === 'ADMIN_AGREE_EMPLOYEE_REFUSE_REWORK'
  )
    return 'primary'
  if (ev.eventType === 'ADMIN_APPROVE' || ev.eventType === 'EMPLOYEE_ACCEPT') return 'success'
  if (ev.eventType === 'EMPLOYEE_REJECT_ASSIGN') return 'warning'
  if (ev.eventType === 'ADMIN_DENY_EMPLOYEE_REJECT') return 'primary'
  if (ev.eventType === 'WORKHOUR_NEGOTIATION_SETTLED') return 'success'
  if (ev.eventType === 'ADMIN_TERMINATION_REQUEST') return 'warning'
  if (ev.eventType === 'EMPLOYEE_TERMINATION_DECISION') return 'success'
  return 'primary'
}
</script>

<template>
  <div v-if="mergedTimeline.length" class="space-y-4">
    <div v-if="flowSteps.length" class="wh-card p-4 border border-slate-200/90">
      <h3 class="text-base font-semibold text-[#0f172a] m-0 mb-3">任务流程概览</h3>
      <el-steps :active="stepActive" finish-status="success" align-center class="flow-steps-wrap">
        <el-step v-for="(s, i) in flowSteps" :key="'fs-' + i" :title="s.title" :description="s.sub" />
      </el-steps>
    </div>

    <div v-if="mergedTimeline.length" class="wh-card p-5 border border-slate-200/90">
      <h3 class="text-base font-semibold text-[#0f172a] m-0 mb-4">
        {{ mode === 'admin' ? '交付与审核记录（按时间顺序）' : '我的提交与打回记录' }}
      </h3>
      <el-timeline>
        <el-timeline-item
          v-for="(ev, idx) in mergedTimeline"
          :key="ev.id ?? 'x-' + idx"
          :timestamp="fmtTime(ev.createdAt)"
          placement="top"
          :type="timelineItemType(ev)"
        >
          <div class="rounded-xl border p-4" :class="cardClass(ev.eventType)">
            <div class="text-sm font-semibold text-slate-800 mb-2">{{ cardTitle(ev, idx) }}</div>
            <div
              v-if="ev.contentHtml && String(ev.contentHtml).trim()"
              class="wh-rich-html ql-snow text-slate-800 text-sm"
              v-html="ev.contentHtml"
            />
            <p v-else class="text-slate-500 text-sm m-0">（无正文）</p>

            <div v-if="(ev.attachments?.length || 0) > 0" class="mt-4 space-y-4 border-t border-slate-200/80 pt-4">
              <div class="text-xs font-medium text-slate-600 m-0">本环节附件</div>
              <div
                v-for="f in ev.attachments"
                :key="'ta-' + ev.id + '-' + (f.id ?? f.fileHash)"
                class="rounded-lg border border-slate-100 bg-white/80 p-3"
              >
                <div class="flex flex-wrap items-center justify-between gap-2 mb-2">
                  <span class="text-sm font-medium text-slate-800">{{ f.originalName || '未命名文件' }}</span>
                  <el-button type="primary" link :icon="Download" @click="downloadAttachment(f)">下载</el-button>
                </div>
                <div v-if="isImageName(f.originalName, f.contentType)" class="flex justify-center">
                  <el-image
                    :src="resolveFileUrl(f.url)"
                    :preview-src-list="[resolveFileUrl(f.url)]"
                    fit="contain"
                    class="max-h-72 rounded-md border border-slate-200 cursor-zoom-in"
                  />
                </div>
                <video
                  v-else-if="isVideoName(f.originalName, f.contentType)"
                  class="w-full max-w-xl rounded-md bg-black mt-1"
                  controls
                  preload="metadata"
                  :src="resolveFileUrl(f.url)"
                />
                <iframe
                  v-else-if="isPdfName(f.originalName, f.contentType)"
                  class="w-full h-64 rounded-md border border-slate-200 bg-slate-50"
                  :src="resolveFileUrl(f.url)"
                />
                <div v-else class="text-xs text-slate-500 flex items-center gap-1">
                  <el-icon><Document /></el-icon>
                  .{{ extOf(f.originalName) || '?' }} 可下载后查看（Word 等请本地打开）
                </div>
              </div>
            </div>
          </div>
        </el-timeline-item>
      </el-timeline>
    </div>
  </div>
</template>

<style scoped>
.flow-steps-wrap :deep(.el-step__title) {
  font-size: 13px;
  line-height: 1.35;
}
.flow-steps-wrap :deep(.el-step__description) {
  font-size: 12px;
}
.wh-rich-html :deep(img) {
  max-width: 100%;
  height: auto;
  border-radius: 8px;
}
.wh-rich-html :deep(p) {
  margin: 0.35em 0;
  line-height: 1.55;
}
</style>
