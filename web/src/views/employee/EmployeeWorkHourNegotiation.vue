<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'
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
import { taskStatusLabel } from '@/utils/taskStatus'
import { taskAdjustmentDefaultHours } from '@/utils/taskBaselineHours'
import AdjustmentRejectReasonDialog from '@/components/adjustment/AdjustmentRejectReasonDialog.vue'
import NegotiationAttachmentsPanel from '@/components/adjustment/NegotiationAttachmentsPanel.vue'
import NegotiationThreadMessages from '@/components/adjustment/NegotiationThreadMessages.vue'

const route = useRoute()
const activeTab = ref('pending')

const pendingLoading = ref(false)
const pendingRows = ref<WorkHourAdjustmentRow[]>([])
const pendingBusyId = ref<number | null>(null)

const detailOpen = ref(false)
const detailRow = ref<WorkHourAdjustmentRow | null>(null)
const detailAttachments = ref<AdjustmentAttachment[]>([])
const rejectDialogOpen = ref(false)
const rejectTarget = ref<WorkHourAdjustmentRow | null>(null)

function openDetail(row: WorkHourAdjustmentRow) {
  detailRow.value = row
  detailAttachments.value = parseAdjustmentAttachments(row.attachmentsJson)
  detailOpen.value = true
}

async function loadPending() {
  pendingLoading.value = true
  try {
    const data = await adjApi.listPendingAdjustments({ page: 1, size: 50 })
    const n = normalizePage<WorkHourAdjustmentRow>(data as never)
    pendingRows.value = n.rows
  } catch {
    pendingRows.value = []
  } finally {
    pendingLoading.value = false
  }
}

async function onConfirm(row: WorkHourAdjustmentRow, ok: boolean) {
  if (!ok) {
    rejectTarget.value = row
    rejectDialogOpen.value = true
    return
  }
  const tip = `确认接受？将把该任务约定工时自 ${row.oldHours} 小时调整为 ${row.newHours} 小时。若任务已完成，同意后将重新置为「进行中」；实际入账工时明细须等您再次提交审核、管理员通过后才会更新。进行中任务仍按「审核通过时」写入工时记录。`
  try {
    await ElMessageBox.confirm(tip, '工时协商', { type: 'warning' })
  } catch {
    return
  }
  pendingBusyId.value = row.id
  try {
    await adjApi.respondAdjustment(row.id, true)
    ElMessage.success('已确认')
    await loadPending()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  } finally {
    pendingBusyId.value = null
  }
}

async function onRejectSubmit(payload: { plain: string; html: string }) {
  const row = rejectTarget.value
  if (!row) return
  pendingBusyId.value = row.id
  try {
    await adjApi.respondAdjustment(row.id, false, payload.plain || undefined, payload.html || undefined)
    ElMessage.success('已拒绝')
    rejectDialogOpen.value = false
    rejectTarget.value = null
    await loadPending()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  } finally {
    pendingBusyId.value = null
  }
}

const reqLoading = ref(false)
const reqRows = ref<WorkHourAdjustmentRow[]>([])
const reqTotal = ref(0)
const reqPage = reactive({ current: 1, size: 10 })

async function loadMyRequests() {
  reqLoading.value = true
  try {
    const data = await adjApi.listMyAdjustmentRequests({
      page: reqPage.current,
      size: reqPage.size,
    })
    const n = normalizePage<WorkHourAdjustmentRow>(data as never)
    reqRows.value = n.rows
    reqTotal.value = n.total
  } catch {
    reqRows.value = []
    reqTotal.value = 0
  } finally {
    reqLoading.value = false
  }
}

function reqStatusLabel(v: string | undefined) {
  const m: Record<string, string> = {
    PENDING_ADMIN: '待管理员审批',
    PENDING: '待我确认（管理员已通过申请）',
    CONFIRMED: '已生效',
    REJECTED: '我已拒绝',
    ADMIN_DECLINED: '管理员已驳回',
    WITHDRAWN: '已撤回',
  }
  return (v && m[v]) || v || '—'
}

async function withdrawMyRequest(row: WorkHourAdjustmentRow) {
  if (!row.canWithdraw) return
  try {
    await ElMessageBox.confirm(
      '撤回后，管理员侧待办通知将删除，无需再审批本申请。确定撤回？',
      '撤回申请',
      { type: 'warning' },
    )
    await adjApi.withdrawAdjustment(row.id)
    ElMessage.success('已撤回')
    reqPage.current = 1
    await loadMyRequests()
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

function onReqPageChange(p: number) {
  reqPage.current = p
  void loadMyRequests()
}

function onReqSizeChange(s: number) {
  reqPage.size = s
  reqPage.current = 1
  void loadMyRequests()
}

const reasonHtmlEmp = ref('')
const empForm = reactive({
  taskId: undefined as number | undefined,
  newHours: taskAdjustmentDefaultHours(null),
  reasonOneLine: '',
})
const taskOptions = ref<Task[]>([])
const taskSearchLoading = ref(false)
const empSaving = ref(false)
const attachUploading = ref(false)
const empAttachments = ref<AdjustmentAttachment[]>([])
/** 上传完成前：本地预览（图片/视频/PDF） */
const empAttachUploadPreview = ref<{ url: string; name: string; kind: 'image' | 'video' | 'pdf' } | null>(null)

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

async function handleEmpAttach(opt: UploadRequestOptions) {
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
    empAttachUploadPreview.value = { url: localPreviewUrl, name: raw.name, kind }
  }
  attachUploading.value = true
  try {
    const res = await uploadFile(raw)
    if (res.url?.trim() || res.objectKey?.trim()) {
      empAttachments.value.push({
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
    empAttachUploadPreview.value = null
    attachUploading.value = false
  }
}

function removeEmpAttach(i: number) {
  empAttachments.value.splice(i, 1)
}

async function submitEmployeeRequest() {
  if (!empForm.taskId) {
    ElMessage.warning('请选择任务')
    return
  }
  const html = reasonHtmlEmp.value || ''
  const plain = empForm.reasonOneLine?.trim() || ''
  if (!plain && (!html || html.replace(/<[^>]+>/g, '').replace(/&nbsp;/g, '').trim() === '')) {
    ElMessage.warning('请填写说明（摘要或富文本至少一种）')
    return
  }
  empSaving.value = true
  try {
    await adjApi.createEmployeeAdjustmentRequest({
      taskId: empForm.taskId,
      newHours: Number(empForm.newHours),
      reason: plain || undefined,
      reasonHtml: html.trim() ? html : undefined,
      attachmentsJson: empAttachments.value.length > 0 ? JSON.stringify(empAttachments.value) : undefined,
    })
    ElMessage.success('已提交，请等待管理员审批')
    empForm.taskId = undefined
    empForm.newHours = taskAdjustmentDefaultHours(null)
    empForm.reasonOneLine = ''
    reasonHtmlEmp.value = ''
    empAttachments.value = []
    activeTab.value = 'mine'
    reqPage.current = 1
    await loadMyRequests()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '提交失败')
  } finally {
    empSaving.value = false
  }
}

function onTabChange(tab: string | number) {
  const t = String(tab)
  if (t === 'pending') void loadPending()
  if (t === 'mine') {
    reqPage.current = 1
    void loadMyRequests()
  }
}

function switchToPendingTab() {
  activeTab.value = 'pending'
  void loadPending()
}

const EMPLOYEE_NEGOTIATION_TABS = new Set(['pending', 'mine', 'create'])

function parseAdjustmentQuery(q: unknown): number | null {
  if (q == null || q === '') return null
  const s = Array.isArray(q) ? q[0] : String(q)
  const n = Number(s)
  return Number.isFinite(n) && n > 0 ? Math.floor(n) : null
}

async function applyEmployeeNegotiationRoute() {
  const tabQ = route.query.tab
  if (typeof tabQ === 'string' && EMPLOYEE_NEGOTIATION_TABS.has(tabQ)) {
    activeTab.value = tabQ
  } else if (route.query.focus === 'pending') {
    activeTab.value = 'pending'
  }
  if (activeTab.value === 'pending') {
    await loadPending()
  } else if (activeTab.value === 'mine') {
    reqPage.current = 1
    await loadMyRequests()
  }
  const adjId = parseAdjustmentQuery(route.query.adjustment)
  if (adjId != null) {
    try {
      const row = await adjApi.getAdjustment(adjId)
      openDetail(row)
    } catch {
      ElMessage.warning('无法打开该协商单')
    }
  }
}

watch(
  () => [route.query.tab, route.query.adjustment, route.query.focus],
  () => {
    void applyEmployeeNegotiationRoute()
  },
)

watch(
  () => empForm.taskId,
  (id) => {
    if (id == null) return
    const t = taskOptions.value.find((x) => x.id === id)
    if (t) empForm.newHours = taskAdjustmentDefaultHours(t)
  },
)

onMounted(() => {
  void remoteSearchTasks('')
  void applyEmployeeNegotiationRoute()
})
</script>

<template>
  <div class="space-y-4">
    <div class="wh-card p-6">
      <h2 class="text-lg font-semibold text-[#0f172a] m-0 mb-1">工时协商中心</h2>
      <p class="text-xs text-slate-500 m-0 mb-4 leading-relaxed">
        除<strong>已取消</strong>、<strong>已过期</strong>外，本人负责的任务均可发起协商调整约定工时（含待接受、待审核、已打回、已完成等）；选任务时可输入<strong>关键词或任务ID</strong>。管理员发起修改时您在此确认或拒绝。
        说明支持富文本与附件。同一任务仅一单进行中的协商。约定工时在协商达成后即可作为下次入账依据；<strong>已有工时明细以审核通过落库为准</strong>（已完成任务重开后须再走一次审核通过后才会改账）。
      </p>

      <el-tabs v-model="activeTab" @tab-change="onTabChange">
        <el-tab-pane label="待我确认" name="pending">
          <el-table v-loading="pendingLoading" :data="pendingRows" stripe empty-text="暂无待确认" class="mt-2">
            <el-table-column prop="id" label="#" width="64" />
            <el-table-column label="任务标题" min-width="140" show-overflow-tooltip>
              <template #default="{ row }">{{ row.taskTitle || '—' }}</template>
            </el-table-column>
            <el-table-column prop="taskId" label="任务ID" width="88" />
            <el-table-column label="原→新" width="120">
              <template #default="{ row }">{{ row.oldHours }} → {{ row.newHours }}</template>
            </el-table-column>
            <el-table-column label="发起方" min-width="120" show-overflow-tooltip>
              <template #default="{ row }">
                <template v-if="row.initiator === 'ADMIN'">
                  管理员{{ row.createdByName ? `（${row.createdByName}）` : '' }}
                </template>
                <template v-else>本人申请</template>
              </template>
            </el-table-column>
            <el-table-column prop="reason" label="摘要" min-width="120" show-overflow-tooltip />
            <el-table-column label="详情" width="88">
              <template #default="{ row }">
                <el-button type="primary" link @click="openDetail(row)">查看</el-button>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="180" fixed="right">
              <template #default="{ row }">
                <el-button
                  link
                  type="success"
                  :loading="pendingBusyId === row.id"
                  @click="onConfirm(row, true)"
                >
                  同意
                </el-button>
                <el-button
                  link
                  type="danger"
                  :loading="pendingBusyId === row.id"
                  @click="onConfirm(row, false)"
                >
                  拒绝
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane label="我发起的申请" name="mine">
          <el-table v-loading="reqLoading" :data="reqRows" stripe empty-text="暂无" class="mt-2">
            <el-table-column prop="id" label="ID" width="72" />
            <el-table-column label="任务标题" min-width="140" show-overflow-tooltip>
              <template #default="{ row }">{{ row.taskTitle || '—' }}</template>
            </el-table-column>
            <el-table-column prop="taskId" label="任务ID" width="88" />
            <el-table-column label="员工" min-width="100" show-overflow-tooltip>
              <template #default="{ row }">{{ row.employeeName || '—' }}</template>
            </el-table-column>
            <el-table-column label="原→新" min-width="120">
              <template #default="{ row }">{{ row.oldHours }}h → {{ row.newHours }}h</template>
            </el-table-column>
            <el-table-column prop="reason" label="摘要" min-width="120" show-overflow-tooltip />
            <el-table-column label="状态" width="160">
              <template #default="{ row }">{{ reqStatusLabel(row.status) }}</template>
            </el-table-column>
            <el-table-column prop="createdAt" label="时间" width="180" />
            <el-table-column label="详情" width="88">
              <template #default="{ row }">
                <el-button type="primary" link @click="openDetail(row)">查看</el-button>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="160" fixed="right">
              <template #default="{ row }">
                <el-button v-if="row.canWithdraw" type="warning" link @click="withdrawMyRequest(row)">
                  撤回
                </el-button>
                <el-button v-else-if="row.status === 'PENDING'" type="primary" link @click="switchToPendingTab">
                  去确认
                </el-button>
              </template>
            </el-table-column>
          </el-table>
          <div class="flex justify-end mt-4">
            <el-pagination
              background
              layout="total, sizes, prev, pager, next"
              :total="reqTotal"
              :page-size="reqPage.size"
              :current-page="reqPage.current"
              :page-sizes="[10, 15, 20, 50]"
              @current-change="onReqPageChange"
              @size-change="onReqSizeChange"
            />
          </div>
        </el-tab-pane>

        <el-tab-pane label="发起申请（找管理员审批）" name="create">
          <div class="max-w-3xl space-y-4 pt-2">
            <el-form label-position="top">
              <el-form-item label="任务（本人负责，已取消/已过期除外）" required>
                <el-select
                  v-model="empForm.taskId"
                  class="w-full"
                  filterable
                  remote
                  clearable
                  reserve-keyword
                  placeholder="关键词或任务ID搜索我的任务"
                  :remote-method="remoteSearchTasks"
                  :loading="taskSearchLoading"
                  @focus="() => remoteSearchTasks('')"
                >
                  <el-option
                    v-for="t in taskOptions"
                    :key="t.id"
                    :label="`任务ID ${t.id} · ${t.title || ''} · ${taskStatusLabel(t.status)}`"
                    :value="t.id"
                  />
                </el-select>
              </el-form-item>
              <el-form-item label="希望调整后的入账工时（小时）" required>
                <el-input-number
                  v-model="empForm.newHours"
                  :min="0.1"
                  :max="10000"
                  :precision="2"
                  :step="0.5"
                  class="!w-full"
                  controls-position="right"
                />
              </el-form-item>
              <el-form-item label="说明摘要（可选）">
                <el-input v-model="empForm.reasonOneLine" type="textarea" :rows="2" />
              </el-form-item>
              <el-form-item label="详细说明（富文本）" required>
                <div class="negotiation-quill-host">
                  <QuillEditor
                    v-model:content="reasonHtmlEmp"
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
                    :http-request="handleEmpAttach"
                    :disabled="attachUploading"
                  >
                    <el-button type="primary" plain :loading="attachUploading">上传文件</el-button>
                  </el-upload>
                  <div
                    v-if="empAttachUploadPreview"
                    class="rounded-lg border border-sky-100 bg-sky-50/60 p-3"
                  >
                    <div class="text-xs text-slate-600 mb-2">正在上传：{{ empAttachUploadPreview.name }}</div>
                    <div v-if="empAttachUploadPreview.kind === 'image'" class="max-h-52 overflow-hidden rounded border bg-white">
                      <img :src="empAttachUploadPreview.url" class="max-h-52 w-full object-contain" alt="" />
                    </div>
                    <video
                      v-else-if="empAttachUploadPreview.kind === 'video'"
                      :src="empAttachUploadPreview.url"
                      controls
                      playsinline
                      class="max-h-52 w-full rounded bg-black object-contain"
                      preload="metadata"
                    />
                    <iframe
                      v-else-if="empAttachUploadPreview.kind === 'pdf'"
                      :src="empAttachUploadPreview.url"
                      class="h-44 w-full rounded border border-slate-200 bg-white"
                    />
                  </div>
                  <NegotiationAttachmentsPanel :attachments="empAttachments" @remove="removeEmpAttach" />
                </div>
              </el-form-item>
            </el-form>
            <el-button type="primary" :loading="empSaving" @click="submitEmployeeRequest">提交申请</el-button>
          </div>
        </el-tab-pane>
      </el-tabs>
    </div>

    <el-drawer v-model="detailOpen" title="协商详情" size="520px" destroy-on-close>
      <template v-if="detailRow">
        <div v-if="detailRow.canWithdraw" class="mb-3">
          <el-button type="warning" plain size="small" @click="withdrawMyRequest(detailRow)">撤回申请</el-button>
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

    <AdjustmentRejectReasonDialog v-model="rejectDialogOpen" title="拒绝工时调整" @submit="onRejectSubmit" />
  </div>
</template>

<style scoped>
/* el-form-item__content 为横向 flex 时，Quill 工具栏与编辑区会被排成一行；外包一层 block 强制纵向堆叠 */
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
.emp-detail-html :deep(img) {
  max-width: 100%;
  height: auto;
}
</style>
