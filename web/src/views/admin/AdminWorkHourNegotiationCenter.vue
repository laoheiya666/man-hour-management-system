<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'
import { useListAutoRefresh } from '@/utils/useListAutoRefresh'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { QuillEditor } from '@vueup/vue-quill'
import '@vueup/vue-quill/dist/vue-quill.snow.css'
import type { UploadRequestOptions } from 'element-plus'
import * as adjApi from '@/api/workHourAdjustments'
import type { WorkHourAdjustmentRow, AdjustmentAttachment } from '@/api/workHourAdjustments'
import { parseAdjustmentAttachments } from '@/api/workHourAdjustments'
import { listTasks, type Task } from '@/api/tasks'
import { uploadFile } from '@/api/files'
import { normalizePage } from '@/utils/pageData'
import { adminListRowSeq } from '@/utils/adminListSeq'
import { taskStatusLabel } from '@/utils/taskStatus'
import { taskAdjustmentDefaultHours } from '@/utils/taskBaselineHours'
import AdjustmentRejectReasonDialog from '@/components/adjustment/AdjustmentRejectReasonDialog.vue'
import NegotiationAttachmentsPanel from '@/components/adjustment/NegotiationAttachmentsPanel.vue'
import NegotiationThreadMessages from '@/components/adjustment/NegotiationThreadMessages.vue'

const route = useRoute()
const activeTab = ref('create')

const ADMIN_NEGOTIATION_TABS = new Set(['create', 'pendingEmp', 'all'])

function parseAdjustmentQuery(q: unknown): number | null {
  if (q == null || q === '') return null
  const s = Array.isArray(q) ? q[0] : String(q)
  const n = Number(s)
  return Number.isFinite(n) && n > 0 ? Math.floor(n) : null
}

async function applyNegotiationRouteQuery() {
  const tabQ = route.query.tab
  if (typeof tabQ === 'string' && ADMIN_NEGOTIATION_TABS.has(tabQ)) {
    activeTab.value = tabQ
  }
  if (activeTab.value === 'pendingEmp' || activeTab.value === 'all') {
    adjPage.current = 1
    await loadAdjustments()
  }
  const adjId = parseAdjustmentQuery(route.query.adjustment)
  if (adjId != null) {
    try {
      const row = await adjApi.getAdjustment(adjId)
      openDetail(row)
    } catch {
      ElMessage.warning('无法加载该协商单，请从列表中查看')
    }
  }
}

const reasonHtmlAdmin = ref('')

const createForm = reactive({
  taskId: undefined as number | undefined,
  newHours: taskAdjustmentDefaultHours(null),
  reasonOneLine: '',
})
const taskOptions = ref<Task[]>([])
const taskSearchLoading = ref(false)
const createSaving = ref(false)
const attachUploading = ref(false)
const adminAttachments = ref<AdjustmentAttachment[]>([])
const adminAttachUploadPreview = ref<{ url: string; name: string; kind: 'image' | 'video' | 'pdf' } | null>(null)

async function remoteSearchTasks(q: string) {
  taskSearchLoading.value = true
  try {
    const data = await listTasks({
      page: 1,
      size: 50,
      keyword: q?.trim() || undefined,
      negotiationPick: true,
    })
    const n = normalizePage<Task>(data as never)
    taskOptions.value = n.rows
  } catch {
    taskOptions.value = []
  } finally {
    taskSearchLoading.value = false
  }
}

async function handleAdminAttach(opt: UploadRequestOptions) {
  const raw = opt.file as File
  const kind = raw.type.startsWith('image/')
    ? 'image'
    : raw.type.startsWith('video/')
      ? 'video'
      : raw.type === 'application/pdf'
        ? 'pdf'
        : null
  let localPreviewUrl: string | null = null
  if (kind) {
    localPreviewUrl = URL.createObjectURL(raw)
    adminAttachUploadPreview.value = { url: localPreviewUrl, name: raw.name, kind }
  }
  attachUploading.value = true
  try {
    const res = await uploadFile(raw)
    if (res.url?.trim() || res.objectKey?.trim()) {
      adminAttachments.value.push({
        url: res.url?.trim() || '',
        originalName: raw.name,
        objectKey: res.objectKey,
      })
      ElMessage.success('已上传')
    } else {
      ElMessage.warning('上传未返回文件地址')
    }
    opt.onSuccess?.(res as never)
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '上传失败')
  } finally {
    if (localPreviewUrl) URL.revokeObjectURL(localPreviewUrl)
    adminAttachUploadPreview.value = null
    attachUploading.value = false
  }
}

function removeAdminAttach(i: number) {
  adminAttachments.value.splice(i, 1)
}

async function submitAdminCreate() {
  if (!createForm.taskId) {
    ElMessage.warning('请选择任务')
    return
  }
  const html = reasonHtmlAdmin.value || ''
  const plain = createForm.reasonOneLine?.trim() || ''
  if (!plain && (!html || html.replace(/<[^>]+>/g, '').replace(/&nbsp;/g, '').trim() === '')) {
    ElMessage.warning('请填写说明（摘要或富文本至少一种）')
    return
  }
  createSaving.value = true
  try {
    await adjApi.createAdjustment({
      taskId: createForm.taskId,
      newHours: Number(createForm.newHours),
      reason: plain || undefined,
      reasonHtml: html.trim() ? html : undefined,
      attachmentsJson:
        adminAttachments.value.length > 0 ? JSON.stringify(adminAttachments.value) : undefined,
    })
    ElMessage.success('已发起，员工将收到通知')
    createForm.taskId = undefined
    createForm.newHours = taskAdjustmentDefaultHours(null)
    createForm.reasonOneLine = ''
    reasonHtmlAdmin.value = ''
    adminAttachments.value = []
    await loadAdjustments()
    activeTab.value = 'all'
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '提交失败')
  } finally {
    createSaving.value = false
  }
}

const adjLoading = ref(false)
const adjRows = ref<WorkHourAdjustmentRow[]>([])
const adjTotal = ref(0)
const adjPage = reactive({ current: 1, size: 10 })
const adjFilters = reactive({
  status: '' as string,
  taskId: undefined as number | undefined,
  userId: undefined as number | undefined,
  keyword: '',
})

const detailOpen = ref(false)
const detailRow = ref<WorkHourAdjustmentRow | null>(null)
const detailAttachments = ref<AdjustmentAttachment[]>([])
const declineDialogOpen = ref(false)
const declineTarget = ref<WorkHourAdjustmentRow | null>(null)

function openDetail(row: WorkHourAdjustmentRow) {
  detailRow.value = row
  detailAttachments.value = parseAdjustmentAttachments(row.attachmentsJson)
  detailOpen.value = true
}

async function loadAdjustments() {
  adjLoading.value = true
  try {
    const status =
      activeTab.value === 'pendingEmp' ? 'PENDING_ADMIN' : adjFilters.status || undefined
    const data = await adjApi.listAdjustmentsAdmin({
      page: adjPage.current,
      size: adjPage.size,
      status: activeTab.value === 'pendingEmp' ? 'PENDING_ADMIN' : status,
      taskId: adjFilters.taskId,
      userId: adjFilters.userId,
      keyword: adjFilters.keyword || undefined,
    })
    const n = normalizePage<WorkHourAdjustmentRow>(data as never)
    adjRows.value = n.rows
    adjTotal.value = n.total
  } catch {
    adjRows.value = []
    adjTotal.value = 0
  } finally {
    adjLoading.value = false
  }
}

function onTabChange(tab: string | number) {
  adjPage.current = 1
  if (tab === 'all' || tab === 'pendingEmp') {
    void loadAdjustments()
  }
}

onMounted(() => {
  void remoteSearchTasks('')
  void applyNegotiationRouteQuery()
})
useListAutoRefresh(() => {
  if (activeTab.value === 'create') return
  void loadAdjustments()
}, 25000)

watch(
  () => [route.query.tab, route.query.adjustment],
  () => {
    void applyNegotiationRouteQuery()
  },
)

watch(
  () => createForm.taskId,
  (id) => {
    if (id == null) return
    const t = taskOptions.value.find((x) => x.id === id)
    if (t) createForm.newHours = taskAdjustmentDefaultHours(t)
  },
)

function onAdjPageChange(p: number) {
  adjPage.current = p
  void loadAdjustments()
}

function onAdjSizeChange(s: number) {
  adjPage.size = s
  adjPage.current = 1
  void loadAdjustments()
}

function searchAdj() {
  adjPage.current = 1
  void loadAdjustments()
}

function adjInitiatorLabel(v: string | undefined) {
  if (v === 'EMPLOYEE') return '员工申请'
  if (v === 'ADMIN') return '管理员发起'
  return v || '—'
}

function adjStatusLabel(v: string | undefined) {
  const m: Record<string, string> = {
    PENDING: '待员工确认',
    PENDING_ADMIN: '待管理员审批',
    CONFIRMED: '已确认',
    REJECTED: '员工已拒绝',
    ADMIN_DECLINED: '管理员已驳回',
    WITHDRAWN: '已撤回',
  }
  return (v && m[v]) || v || '—'
}

async function withdrawAdjustment(row: WorkHourAdjustmentRow) {
  if (!row.canWithdraw) return
  try {
    await ElMessageBox.confirm(
      '撤回后，对方将不再看到待处理的协商与相关通知（已发出的待办通知会删除）。确定撤回？',
      '撤回协商',
      { type: 'warning' },
    )
    await adjApi.withdrawAdjustment(row.id)
    ElMessage.success('已撤回')
    await loadAdjustments()
    if (detailRow.value?.id === row.id) {
      try {
        detailRow.value = await adjApi.getAdjustment(row.id)
        detailAttachments.value = parseAdjustmentAttachments(detailRow.value.attachmentsJson)
      } catch {
        detailOpen.value = false
      }
    }
  } catch (e) {
    if (e === 'cancel' || e === 'close') return
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  }
}

async function approveEmployeeAdjustment(row: WorkHourAdjustmentRow) {
  try {
    await ElMessageBox.confirm(
      '通过后约定工时立即生效（员工发起的申请无需员工再次确认）；若任务已完成将回到进行中，入账明细须待员工再次提交审核、您通过后方更新。',
      '审批',
      { type: 'warning' },
    )
    await adjApi.adminReviewEmployeeAdjustment(row.id, true)
    ElMessage.success('已通过')
    await loadAdjustments()
  } catch (e) {
    if (e === 'cancel' || e === 'close') return
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  }
}

function declineEmployeeAdjustment(row: WorkHourAdjustmentRow) {
  declineTarget.value = row
  declineDialogOpen.value = true
}

async function onDeclineSubmit(payload: { plain: string; html: string }) {
  const row = declineTarget.value
  if (!row) return
  try {
    await adjApi.adminReviewEmployeeAdjustment(
      row.id,
      false,
      payload.plain || undefined,
      payload.html || undefined
    )
    ElMessage.success('已驳回')
    declineDialogOpen.value = false
    declineTarget.value = null
    await loadAdjustments()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  }
}
</script>

<template>
  <div class="negotiation-root wh-card p-6">
    <h2 class="text-lg font-semibold text-[#0f172a] m-0 mb-1">工时协商中心</h2>
    <p class="text-xs text-slate-500 m-0 mb-4 leading-relaxed">
      除<strong>已取消</strong>、<strong>已过期</strong>外，所选任务均可发起协商调整<strong>约定工时</strong>（含待接受、待审核、已打回、已完成等）；双方需达成一致。搜索任务时可输入<strong>标题关键词或任务ID</strong>。已完成任务同意后任务回到「进行中」，<strong>已有工时记录</strong>须等员工再次走审核流程、管理员通过后才按新约定更新。
      说明支持富文本与附件（PDF/Word/图片等），对方在详情中可查看。同一任务同时仅允许一单「进行中」协商。
    </p>

    <el-tabs v-model="activeTab" class="negotiation-tabs" @tab-change="onTabChange">
      <el-tab-pane label="发起协商（管理员）" name="create">
        <div class="max-w-3xl space-y-4 pt-2">
          <el-form label-position="top">
            <el-form-item label="任务" required>
              <el-select
                v-model="createForm.taskId"
                class="w-full"
                filterable
                remote
                clearable
                reserve-keyword
                placeholder="关键词或任务ID（标题模糊 / ID精确）"
                :remote-method="remoteSearchTasks"
                :loading="taskSearchLoading"
                @focus="() => remoteSearchTasks('')"
              >
                <el-option
                  v-for="t in taskOptions"
                  :key="t.id"
                  :label="`任务ID ${t.id} · ${t.title || ''} · 员工 ${t.assigneeName || '—'} · ${taskStatusLabel(t.status)}`"
                  :value="t.id"
                />
              </el-select>
            </el-form-item>
            <el-form-item label="拟调整后的入账工时（小时）" required>
              <el-input-number
                v-model="createForm.newHours"
                :min="0.1"
                :max="10000"
                :precision="2"
                :step="0.5"
                class="!w-full"
                controls-position="right"
              />
            </el-form-item>
            <el-form-item label="说明摘要（纯文本，可选，用于列表与通知摘抄）">
              <el-input v-model="createForm.reasonOneLine" type="textarea" :rows="2" placeholder="一句话摘要" />
            </el-form-item>
            <el-form-item label="详细说明（富文本）" required>
              <div class="negotiation-quill-host">
                <QuillEditor
                  v-model:content="reasonHtmlAdmin"
                  content-type="html"
                  theme="snow"
                  class="wh-quill negotiation-quill-editor"
                />
              </div>
            </el-form-item>
            <el-form-item label="附件">
              <div class="flex w-full min-w-0 flex-col gap-3">
                <el-upload
                  :multiple="true"
                  :show-file-list="false"
                  :http-request="handleAdminAttach"
                  :disabled="attachUploading"
                >
                  <el-button type="primary" plain :loading="attachUploading">上传文件</el-button>
                </el-upload>
                <div
                  v-if="adminAttachUploadPreview"
                  class="rounded-lg border border-sky-100 bg-sky-50/60 p-3"
                >
                  <div class="text-xs text-slate-600 mb-2">正在上传：{{ adminAttachUploadPreview.name }}</div>
                  <div v-if="adminAttachUploadPreview.kind === 'image'" class="max-h-52 overflow-hidden rounded border bg-white">
                    <img :src="adminAttachUploadPreview.url" class="max-h-52 w-full object-contain" alt="" />
                  </div>
                  <video
                    v-else-if="adminAttachUploadPreview.kind === 'video'"
                    :src="adminAttachUploadPreview.url"
                    controls
                    playsinline
                    class="max-h-52 w-full rounded bg-black object-contain"
                    preload="metadata"
                  />
                  <iframe
                    v-else-if="adminAttachUploadPreview.kind === 'pdf'"
                    :src="adminAttachUploadPreview.url"
                    class="h-44 w-full rounded border border-slate-200 bg-white"
                  />
                </div>
                <NegotiationAttachmentsPanel
                  :attachments="adminAttachments"
                  @remove="removeAdminAttach"
                />
              </div>
            </el-form-item>
          </el-form>
          <el-button type="primary" :loading="createSaving" @click="submitAdminCreate">提交发起</el-button>
        </div>
      </el-tab-pane>

      <el-tab-pane label="待我审批（员工申请）" name="pendingEmp">
        <el-table v-loading="adjLoading" :data="adjRows" stripe empty-text="暂无" class="mt-2">
          <el-table-column label="序列" width="72" align="center">
            <template #default="{ $index }">{{ adminListRowSeq(adjPage.current, adjPage.size, $index) }}</template>
          </el-table-column>
          <el-table-column prop="id" label="协商单ID" width="96" />
          <el-table-column label="任务标题" min-width="140" show-overflow-tooltip>
            <template #default="{ row }">{{ row.taskTitle || '—' }}</template>
          </el-table-column>
          <el-table-column prop="taskId" label="任务ID" width="88" />
          <el-table-column label="员工" min-width="100" show-overflow-tooltip>
            <template #default="{ row }">{{ row.employeeName || (row.userId != null ? `ID ${row.userId}` : '—') }}</template>
          </el-table-column>
          <el-table-column prop="oldHours" label="原工时" width="88" />
          <el-table-column prop="newHours" label="新工时" width="88" />
          <el-table-column label="发起" width="100">
            <template #default="{ row }">
              {{ adjInitiatorLabel(row.initiator) }}
            </template>
          </el-table-column>
          <el-table-column label="状态" width="120">
            <template #default="{ row }">{{ adjStatusLabel(row.status) }}</template>
          </el-table-column>
          <el-table-column prop="reason" label="摘要" min-width="120" show-overflow-tooltip />
          <el-table-column label="详情" width="100">
            <template #default="{ row }">
              <el-button type="primary" link @click="openDetail(row)">查看</el-button>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="160" fixed="right">
            <template #default="{ row }">
              <template v-if="row.status === 'PENDING_ADMIN'">
                <el-button type="success" link @click="approveEmployeeAdjustment(row)">通过</el-button>
                <el-button type="danger" link @click="declineEmployeeAdjustment(row)">驳回</el-button>
              </template>
            </template>
          </el-table-column>
        </el-table>
        <div class="flex justify-end mt-4">
          <el-pagination
            background
            layout="total, sizes, prev, pager, next"
            :total="adjTotal"
            :page-size="adjPage.size"
            :current-page="adjPage.current"
            :page-sizes="[10, 15, 20, 50]"
            @current-change="onAdjPageChange"
            @size-change="onAdjSizeChange"
          />
        </div>
      </el-tab-pane>

      <el-tab-pane label="全部协商记录" name="all">
        <div class="flex flex-wrap gap-2 mb-4 mt-2">
          <el-select v-model="adjFilters.status" placeholder="状态" clearable class="!w-44" @change="searchAdj">
            <el-option label="待员工确认" value="PENDING" />
            <el-option label="待管理员审批" value="PENDING_ADMIN" />
            <el-option label="已确认" value="CONFIRMED" />
            <el-option label="员工已拒绝" value="REJECTED" />
            <el-option label="管理员已驳回" value="ADMIN_DECLINED" />
            <el-option label="已撤回" value="WITHDRAWN" />
          </el-select>
          <el-input-number
            v-model="adjFilters.taskId"
            placeholder="任务ID"
            :min="1"
            class="!w-32"
            controls-position="right"
          />
          <el-input-number
            v-model="adjFilters.userId"
            placeholder="用户ID"
            :min="1"
            class="!w-32"
            controls-position="right"
          />
          <el-input v-model="adjFilters.keyword" placeholder="摘要/HTML 关键字" clearable class="!w-40" @keyup.enter="searchAdj" />
          <el-button type="primary" @click="searchAdj">查询</el-button>
        </div>
        <el-table v-loading="adjLoading" :data="adjRows" stripe empty-text="暂无">
          <el-table-column label="序列" width="72" align="center">
            <template #default="{ $index }">{{ adminListRowSeq(adjPage.current, adjPage.size, $index) }}</template>
          </el-table-column>
          <el-table-column prop="id" label="协商单ID" width="96" />
          <el-table-column label="任务标题" min-width="140" show-overflow-tooltip>
            <template #default="{ row }">{{ row.taskTitle || '—' }}</template>
          </el-table-column>
          <el-table-column prop="taskId" label="任务ID" width="88" />
          <el-table-column label="员工" min-width="108" show-overflow-tooltip>
            <template #default="{ row }">{{ row.employeeName || (row.userId != null ? `ID ${row.userId}` : '—') }}</template>
          </el-table-column>
          <el-table-column prop="oldHours" label="原工时" width="88" />
          <el-table-column prop="newHours" label="新工时" width="88" />
          <el-table-column label="发起方" width="112">
            <template #default="{ row }">{{ adjInitiatorLabel(row.initiator) }}</template>
          </el-table-column>
          <el-table-column label="状态" width="132">
            <template #default="{ row }">{{ adjStatusLabel(row.status) }}</template>
          </el-table-column>
          <el-table-column prop="reason" label="摘要" min-width="140" show-overflow-tooltip />
          <el-table-column label="详情" width="100">
            <template #default="{ row }">
              <el-button type="primary" link @click="openDetail(row)">查看</el-button>
            </template>
          </el-table-column>
          <el-table-column label="时间" width="180" prop="createdAt" />
          <el-table-column label="操作" width="200" fixed="right">
            <template #default="{ row }">
              <template v-if="row.status === 'PENDING_ADMIN'">
                <el-button type="success" link @click="approveEmployeeAdjustment(row)">通过</el-button>
                <el-button type="danger" link @click="declineEmployeeAdjustment(row)">驳回</el-button>
              </template>
              <el-button v-if="row.canWithdraw" type="warning" link @click="withdrawAdjustment(row)">
                撤回
              </el-button>
              <span
                v-if="row.status !== 'PENDING_ADMIN' && !row.canWithdraw"
                class="text-slate-400 text-xs"
              >—</span>
            </template>
          </el-table-column>
        </el-table>
        <div class="flex justify-end mt-4">
          <el-pagination
            background
            layout="total, sizes, prev, pager, next"
            :total="adjTotal"
            :page-size="adjPage.size"
            :current-page="adjPage.current"
            :page-sizes="[10, 15, 20, 50, 100]"
            @current-change="onAdjPageChange"
            @size-change="onAdjSizeChange"
          />
        </div>
      </el-tab-pane>
    </el-tabs>

    <el-drawer v-model="detailOpen" title="协商详情" size="520px" destroy-on-close>
      <template v-if="detailRow">
        <div v-if="detailRow.canWithdraw" class="mb-3">
          <el-button type="warning" plain size="small" @click="withdrawAdjustment(detailRow)">撤回申请</el-button>
        </div>
        <p class="text-sm text-slate-600">
          单号 #{{ detailRow.id }} · {{ detailRow.taskTitle || '任务' }} · 任务ID {{ detailRow.taskId }} ·
          {{ detailRow.oldHours }}h → {{ detailRow.newHours }}h
        </p>
        <p v-if="detailRow.employeeName" class="text-sm text-slate-600 mt-1">
          <strong>员工：</strong>{{ detailRow.employeeName }}
        </p>
        <div class="mt-4">
          <div class="text-sm font-medium text-slate-700 mb-2">沟通记录</div>
          <NegotiationThreadMessages
            v-if="detailRow.negotiationThread?.length"
            :items="detailRow.negotiationThread"
          />
        </div>
        <div v-if="detailAttachments.length" class="mt-4">
          <div class="text-sm font-medium text-slate-700 mb-2">附件</div>
          <NegotiationAttachmentsPanel :attachments="detailAttachments" :show-remove="false" />
        </div>
      </template>
    </el-drawer>

    <AdjustmentRejectReasonDialog
      v-model="declineDialogOpen"
      title="驳回员工工时申请"
      @submit="onDeclineSubmit"
    />
  </div>
</template>

<style scoped>
/* 与公告发布页一致：避免 el-form-item 横向 flex 把 Quill 工具栏与编辑区分成两列 */
.negotiation-quill-host {
  display: block;
  width: 100%;
  min-width: 0;
}
.negotiation-quill-editor {
  width: 100%;
  min-height: 200px;
}
.negotiation-quill-host :deep(.ql-toolbar.ql-snow),
.negotiation-quill-host :deep(.ql-container.ql-snow) {
  display: block !important;
  float: none !important;
  width: 100% !important;
  max-width: 100%;
  box-sizing: border-box;
}
.negotiation-quill-host :deep(.ql-toolbar.ql-snow) {
  border-radius: 8px 8px 0 0;
  border-color: rgb(226 232 240);
}
.negotiation-quill-host :deep(.ql-container.ql-snow) {
  min-height: 180px;
  border-top: 0 !important;
  border-radius: 0 0 8px 8px;
  border-color: rgb(226 232 240);
}
.negotiation-tabs :deep(.el-tabs__header) {
  margin-bottom: 0;
}
.adj-detail-html :deep(img) {
  max-width: 100%;
  height: auto;
}
</style>
