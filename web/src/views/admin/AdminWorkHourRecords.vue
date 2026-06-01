<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useListAutoRefresh } from '@/utils/useListAutoRefresh'
import { ElMessage } from 'element-plus'
import { ArrowDown } from '@element-plus/icons-vue'
import { QuillEditor } from '@vueup/vue-quill'
import '@vueup/vue-quill/dist/vue-quill.snow.css'
import type { UploadRequestOptions } from 'element-plus'
import * as workHoursApi from '@/api/workHours'
import type { WorkHourEntry, WorkHourListParams } from '@/api/workHours'
import * as adjApi from '@/api/workHourAdjustments'
import type { AdjustmentAttachment } from '@/api/workHourAdjustments'
import { uploadFile } from '@/api/files'
import { normalizePage } from '@/utils/pageData'
import { adminListRowSeq } from '@/utils/adminListSeq'
import { taskStatusLabel } from '@/utils/taskStatus'
import NegotiationAttachmentsPanel from '@/components/adjustment/NegotiationAttachmentsPanel.vue'
import { dateRangeShortcuts, localYmd } from '@/utils/listDateQuery'

const loading = ref(false)
const rows = ref<WorkHourEntry[]>([])
const total = ref(0)
const page = reactive({ current: 1, size: 10 })

const filters = reactive({
  userId: undefined as number | undefined,
  taskId: undefined as number | undefined,
  taskTitle: '',
  projectTitle: '',
  projectCreatedRange: [] as string[],
  taskAssignedRange: [] as string[],
  assigneeKeyword: '',
  reworkRound: undefined as number | undefined,
  hoursMin: undefined as number | undefined,
  hoursMax: undefined as number | undefined,
  remark: '',
  dateRange: [] as string[],
})

/** 按工时记录落库时间（创建日），仅本地日历今日 */
const onlyTodayRecord = ref(false)

function pickRange(r: string[]): [string | undefined, string | undefined] {
  return r && r.length === 2 ? [r[0], r[1]] : [undefined, undefined]
}

watch(
  () => filters.dateRange,
  (dr) => {
    if (!onlyTodayRecord.value) return
    const t = localYmd()
    if (!dr || dr.length !== 2 || dr[0] !== t || dr[1] !== t) {
      onlyTodayRecord.value = false
    }
  },
  { deep: true },
)

function onOnlyTodayRecordChange(on: boolean) {
  if (on) {
    const t = localYmd()
    filters.dateRange = [t, t]
  } else {
    filters.dateRange = []
  }
  searchWh()
}

function listParams(): WorkHourListParams {
  const [pf, pt] = pickRange(filters.projectCreatedRange)
  const [af, at] = pickRange(filters.taskAssignedRange)
  let rf: string | undefined
  let rt: string | undefined
  if (onlyTodayRecord.value) {
    const t = localYmd()
    rf = t
    rt = t
  } else {
    ;[rf, rt] = pickRange(filters.dateRange)
  }
  return {
    page: page.current,
    size: page.size,
    userId: filters.userId,
    taskId: filters.taskId,
    taskTitle: filters.taskTitle.trim() || undefined,
    projectTitle: filters.projectTitle.trim() || undefined,
    projectCreatedFrom: pf,
    projectCreatedTo: pt,
    taskAssignedFrom: af,
    taskAssignedTo: at,
    assigneeKeyword: filters.assigneeKeyword.trim() || undefined,
    reworkRound: filters.reworkRound,
    hoursMin: filters.hoursMin,
    hoursMax: filters.hoursMax,
    remark: filters.remark.trim() || undefined,
    createdFrom: rf,
    createdTo: rt,
  }
}

function fmtDt(s?: string | null) {
  if (!s) return '—'
  return String(s).replace('T', ' ').replace(/\.\d+$/, '').slice(0, 19)
}

const displayRows = computed(() => rows.value)

async function load() {
  loading.value = true
  try {
    const data = await workHoursApi.listWorkHours(listParams())
    const n = normalizePage<WorkHourEntry>(data as never)
    rows.value = n.rows
    total.value = n.total
  } catch {
    rows.value = []
    total.value = 0
    ElMessage.warning('无法加载工时数据')
  } finally {
    loading.value = false
  }
}

onMounted(() => void load())
useListAutoRefresh(() => void load(), 25000)

function onPageChange(p: number) {
  page.current = p
  void load()
}

function onSizeChange(s: number) {
  page.size = s
  page.current = 1
  void load()
}

function searchWh() {
  page.current = 1
  void load()
}

function onExportCommand(cmd: string) {
  if (cmd === 'full' || cmd === 'simple') void doExport(cmd)
}

async function doExport(mode: 'full' | 'simple') {
  try {
    await workHoursApi.downloadWorkHoursExport({ mode, ...listParams(), page: undefined, size: undefined })
    ElMessage.success(mode === 'full' ? '完整版已开始下载' : '简版已开始下载')
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '导出失败')
  }
}

const createOpen = ref(false)
const editOpen = ref(false)
const saving = ref(false)
const createForm = reactive({
  taskId: undefined as number | undefined,
  hours: 1 as number,
  remark: '',
  isRework: false,
})
const editRemark = ref('')

const adjOpen = ref(false)
const adjSaving = ref(false)
const adjForm = reactive({ taskId: undefined as number | undefined, newHours: 1 as number })
/** 发起调整弹窗内展示：任务名称、状态（来自当前行） */
const adjTaskMeta = ref<{ title?: string | null; status?: string | null } | null>(null)
const adjReasonOneLine = ref('')
const adjReasonHtml = ref('')
const adjAttachments = ref<AdjustmentAttachment[]>([])
const adjAttachUploading = ref(false)
const adjAttachUploadPreview = ref<{ url: string; name: string; kind: 'image' | 'video' | 'pdf' } | null>(null)

const editingId = ref<number | null>(null)

function openCreate() {
  createForm.taskId = undefined
  createForm.hours = 1
  createForm.remark = ''
  createForm.isRework = false
  createOpen.value = true
}

function openEdit(row: WorkHourEntry) {
  editingId.value = row.id
  editRemark.value = row.remark || ''
  editOpen.value = true
}

/** 已过期 / 已取消任务不可发起工时协商（与后端 TaskStatus 一致） */
function taskAllowsAdjustment(row: WorkHourEntry) {
  const s = row.taskStatus
  return s !== 'EXPIRED' && s !== 'CANCELLED'
}

function openAdjustment(row: WorkHourEntry) {
  if (!taskAllowsAdjustment(row)) {
    ElMessage.warning('已过期或已取消的任务不可申请调整工时')
    return
  }
  adjForm.taskId = row.taskId
  adjForm.newHours = Math.max(0.1, Number(row.hours ?? 1))
  adjTaskMeta.value = { title: row.taskTitle, status: row.taskStatus ?? null }
  adjReasonOneLine.value = ''
  adjReasonHtml.value = ''
  adjAttachments.value = []
  adjOpen.value = true
}

const adjTaskDisplayLine = computed(() => {
  const id = adjForm.taskId
  if (id == null) return '—'
  const title = adjTaskMeta.value?.title?.trim() || '—'
  const stRaw = adjTaskMeta.value?.status
  const stLabel = stRaw ? taskStatusLabel(stRaw) : '—'
  return `任务ID ${id} · ${title} · ${stLabel}`
})

function removeAdjAttach(i: number) {
  adjAttachments.value.splice(i, 1)
}

async function handleAdjAttach(opt: UploadRequestOptions) {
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
    adjAttachUploadPreview.value = { url: localPreviewUrl, name: raw.name, kind }
  }
  adjAttachUploading.value = true
  try {
    const res = await uploadFile(raw)
    if (res.url?.trim() || res.objectKey?.trim()) {
      adjAttachments.value.push({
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
    adjAttachUploadPreview.value = null
    adjAttachUploading.value = false
  }
}

async function submitAdj() {
  if (!adjForm.taskId) {
    ElMessage.warning('缺少任务 ID')
    return
  }
  const html = adjReasonHtml.value || ''
  const plain = adjReasonOneLine.value?.trim() || ''
  if (!plain && (!html || html.replace(/<[^>]+>/g, '').replace(/&nbsp;/g, '').trim() === '')) {
    ElMessage.warning('请填写说明（摘要或富文本至少一种）')
    return
  }
  adjSaving.value = true
  try {
    await adjApi.createAdjustment({
      taskId: adjForm.taskId,
      newHours: Number(adjForm.newHours),
      reason: plain || undefined,
      reasonHtml: html.trim() ? html : undefined,
      attachmentsJson: adjAttachments.value.length > 0 ? JSON.stringify(adjAttachments.value) : undefined,
    })
    ElMessage.success('已发起工时调整，请在「工时协商中心」或通知中跟进')
    adjOpen.value = false
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '失败')
  } finally {
    adjSaving.value = false
  }
}

async function submitCreate() {
  if (!createForm.taskId) {
    ElMessage.warning('请选择或填写任务 ID')
    return
  }
  saving.value = true
  try {
    await workHoursApi.createWorkHour({
      taskId: createForm.taskId,
      hours: Number(createForm.hours),
      remark: createForm.remark,
      isRework: createForm.isRework,
    })
    ElMessage.success('已新增')
    createOpen.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '失败')
  } finally {
    saving.value = false
  }
}

async function submitEditRemark() {
  if (editingId.value == null) return
  saving.value = true
  try {
    await workHoursApi.updateWorkHour(editingId.value, { remark: editRemark.value })
    ElMessage.success('已保存')
    editOpen.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '失败')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <div class="wh-card p-6">
    <div class="flex flex-wrap items-center justify-between gap-4 mb-4">
      <h2 class="text-lg font-semibold text-[#0f172a] m-0">工时记录</h2>
      <div class="flex flex-wrap gap-2">
        <el-dropdown trigger="click" @command="onExportCommand">
          <el-button type="primary">
            导出 Excel
            <el-icon class="el-icon--right"><ArrowDown /></el-icon>
          </el-button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="full">完整版（全部列）</el-dropdown-item>
              <el-dropdown-item command="simple">简版（系统设置中选列）</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
        <el-button type="success" plain @click="openCreate">新增记录</el-button>
      </div>
    </div>
    <p class="text-xs text-slate-500 m-0 mb-4">
      可按任务、项目、负责人、时间、工时区间等多条件组合筛选（与导出条件一致）。编辑记录仅可修改<strong>备注</strong>；如需修改入账工时请使用「申请调整工时」，记录将出现在<strong>工时调整记录</strong>。
    </p>

    <div class="rounded-xl border border-slate-100 bg-slate-50/80 p-4 mb-4 space-y-3">
      <div class="flex flex-wrap gap-2 items-end">
        <el-input-number v-model="filters.userId" placeholder="员工ID" :min="1" class="!w-36" controls-position="right" />
        <el-input-number v-model="filters.taskId" placeholder="任务ID" :min="1" class="!w-36" controls-position="right" />
        <el-input v-model="filters.taskTitle" placeholder="任务标题或ID" clearable class="!w-44" @keyup.enter="searchWh" />
        <el-input v-model="filters.projectTitle" placeholder="项目名称" clearable class="!w-40" @keyup.enter="searchWh" />
        <el-input v-model="filters.assigneeKeyword" placeholder="负责人(登录名或显示名)" clearable class="!w-44" @keyup.enter="searchWh" />
        <el-input-number v-model="filters.reworkRound" placeholder="打回次数" :min="0" class="!w-32" controls-position="right" />
      </div>
      <div class="flex flex-wrap gap-2 items-end">
        <div class="wh-daterange-clip">
          <el-date-picker
            v-model="filters.projectCreatedRange"
            type="daterange"
            unlink-panels
            range-separator="至"
            start-placeholder="项目创建起"
            end-placeholder="项目创建止"
            value-format="YYYY-MM-DD"
            :shortcuts="dateRangeShortcuts"
            class="!w-full"
          />
        </div>
        <div class="wh-daterange-clip">
          <el-date-picker
            v-model="filters.taskAssignedRange"
            type="daterange"
            unlink-panels
            range-separator="至"
            start-placeholder="任务下发起"
            end-placeholder="任务下发止"
            value-format="YYYY-MM-DD"
            :shortcuts="dateRangeShortcuts"
            class="!w-full"
          />
        </div>
        <div class="wh-daterange-clip">
          <el-date-picker
            v-model="filters.dateRange"
            type="daterange"
            unlink-panels
            range-separator="至"
            start-placeholder="记录时间起"
            end-placeholder="记录时间止"
            value-format="YYYY-MM-DD"
            :shortcuts="dateRangeShortcuts"
            class="!w-full"
          />
        </div>
        <div
          class="flex items-center gap-2 h-8 px-2 rounded-lg border border-slate-200 bg-white shrink-0"
          title="按本条工时记录落库时间（创建日），仅本地日历今日"
        >
          <el-switch v-model="onlyTodayRecord" size="small" @change="onOnlyTodayRecordChange" />
          <span class="text-xs text-slate-600 whitespace-nowrap">仅看今日记录</span>
        </div>
      </div>
      <div class="flex flex-wrap gap-2 items-end">
        <el-input-number v-model="filters.hoursMin" placeholder="工时≥" :min="0" :precision="2" :step="0.5" class="!w-32" controls-position="right" />
        <el-input-number v-model="filters.hoursMax" placeholder="工时≤" :min="0" :precision="2" :step="0.5" class="!w-32" controls-position="right" />
        <el-input v-model="filters.remark" placeholder="备注包含" clearable class="!w-48" @keyup.enter="searchWh" />
        <el-button type="primary" @click="searchWh">查询</el-button>
      </div>
    </div>

    <el-table v-loading="loading" :data="displayRows" stripe empty-text="暂无数据">
      <el-table-column label="序列" width="72" align="center">
        <template #default="{ $index }">{{ adminListRowSeq(page.current, page.size, $index) }}</template>
      </el-table-column>
      <el-table-column prop="id" label="记录ID" width="88" />
      <el-table-column prop="taskId" label="任务ID" width="88" />
      <el-table-column label="任务标题" min-width="140" show-overflow-tooltip>
        <template #default="{ row }">
          {{ row.taskTitle || '—' }}
        </template>
      </el-table-column>
      <el-table-column label="项目名称" min-width="140" show-overflow-tooltip>
        <template #default="{ row }">
          {{ row.projectTitle || '—' }}
        </template>
      </el-table-column>
      <el-table-column
        label="初次工时（分配时）"
        min-width="178"
        header-cell-class-name="wh-th-nowrap"
      >
        <template #default="{ row }">
          {{
            row.stdWorkHourAssign != null && row.stdWorkHourAssign !== ''
              ? row.stdWorkHourAssign
              : '—'
          }}
        </template>
      </el-table-column>
      <el-table-column
        label="项目最后完成工时（实际结算）"
        min-width="220"
        header-cell-class-name="wh-th-nowrap"
      >
        <template #default="{ row }">
          {{
            row.projectSettlementWorkHours != null && row.projectSettlementWorkHours !== ''
              ? row.projectSettlementWorkHours
              : row.projectLastCompletedWorkHours != null && row.projectLastCompletedWorkHours !== ''
                ? row.projectLastCompletedWorkHours
                : '—'
          }}
        </template>
      </el-table-column>
      <el-table-column label="项目创建时间" width="170">
        <template #default="{ row }">
          {{ fmtDt(row.projectCreatedAt) }}
        </template>
      </el-table-column>
      <el-table-column label="任务下发时间" width="170">
        <template #default="{ row }">
          {{ fmtDt(row.taskAssignedAt) }}
        </template>
      </el-table-column>
      <el-table-column label="负责人" width="140">
        <template #default="{ row }">
          {{ row.assigneeLabel || '—' }}
        </template>
      </el-table-column>
      <el-table-column label="返工次数" width="88">
        <template #default="{ row }">
          {{ row.reworkRound ?? 0 }}
        </template>
      </el-table-column>
      <el-table-column label="本段入账工时(h)" min-width="138" header-cell-class-name="wh-th-nowrap">
        <template #default="{ row }">
          {{ row.initialWorkHours != null && row.initialWorkHours !== '' ? row.initialWorkHours : row.hours ?? '—' }}
        </template>
      </el-table-column>
      <el-table-column prop="remark" label="备注" min-width="120" show-overflow-tooltip />
      <el-table-column label="记录时间" width="170">
        <template #default="{ row }">
          {{ fmtDt(row.workDate) }}
        </template>
      </el-table-column>
      <el-table-column label="操作" width="220" fixed="right">
        <template #default="{ row }">
          <el-button type="primary" link @click="openEdit(row)">编辑备注</el-button>
          <el-button
            v-if="taskAllowsAdjustment(row)"
            type="warning"
            link
            @click="openAdjustment(row)"
          >
            申请调整工时
          </el-button>
        </template>
      </el-table-column>
    </el-table>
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

    <el-dialog v-model="createOpen" title="新增工时记录" width="480px" destroy-on-close>
      <el-form label-position="top">
        <el-form-item label="任务 ID（负责人与任务关联自动带出）" required>
          <el-input-number v-model="createForm.taskId" :min="1" class="!w-full" controls-position="right" />
        </el-form-item>
        <el-form-item label="工时（小时）" required>
          <el-input-number v-model="createForm.hours" :min="0.01" :precision="2" :step="0.5" class="!w-full" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="createForm.remark" type="textarea" :rows="3" />
        </el-form-item>
        <el-form-item label="返工段工时">
          <el-switch v-model="createForm.isRework" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createOpen = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitCreate">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="editOpen" title="编辑备注" width="480px" destroy-on-close>
      <p class="text-xs text-slate-500 m-0 mb-3">仅支持修改备注，其它字段不可在此变更。</p>
      <el-form label-position="top">
        <el-form-item label="备注">
          <el-input v-model="editRemark" type="textarea" :rows="4" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editOpen = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitEditRemark">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="adjOpen" title="发起工时调整" width="640px" destroy-on-close align-center>
      <p class="text-xs text-slate-500 m-0 mb-3">
        与「工时协商中心」一致：说明支持富文本与附件；双方同意后约定工时生效。若任务当前为<strong>已完成</strong>，确认后任务将回到<strong>进行中</strong>，<strong>工时记录中的入账小时数须等员工再次提交审核、管理员通过后</strong>才按新约定更新。
      </p>
      <el-form label-position="top">
        <el-form-item label="任务" required>
          <el-input :model-value="adjTaskDisplayLine" readonly />
        </el-form-item>
        <el-form-item label="新工时（小时）" required>
          <el-input-number
            v-model="adjForm.newHours"
            :min="0.1"
            :max="10000"
            :precision="2"
            :step="0.5"
            class="!w-full"
            controls-position="right"
          />
        </el-form-item>
        <el-form-item label="说明摘要（可选）">
          <el-input v-model="adjReasonOneLine" type="textarea" :rows="2" placeholder="列表与通知摘抄" />
        </el-form-item>
        <el-form-item label="详细说明（富文本）" required>
          <div class="negotiation-quill-host">
            <QuillEditor
              v-model:content="adjReasonHtml"
              content-type="html"
              theme="snow"
              class="wh-quill negotiation-quill-editor-adj"
            />
          </div>
        </el-form-item>
        <el-form-item label="附件">
          <div class="flex w-full min-w-0 flex-col gap-3">
            <el-upload
              :multiple="true"
              :show-file-list="false"
              :http-request="handleAdjAttach"
              :disabled="adjAttachUploading"
            >
              <el-button type="primary" plain :loading="adjAttachUploading">上传文件</el-button>
            </el-upload>
            <div
              v-if="adjAttachUploadPreview"
              class="rounded-lg border border-sky-100 bg-sky-50/60 p-3"
            >
              <div class="text-xs text-slate-600 mb-2">正在上传：{{ adjAttachUploadPreview.name }}</div>
              <div v-if="adjAttachUploadPreview.kind === 'image'" class="max-h-52 overflow-hidden rounded border bg-white">
                <img :src="adjAttachUploadPreview.url" class="max-h-52 w-full object-contain" alt="" />
              </div>
              <video
                v-else-if="adjAttachUploadPreview.kind === 'video'"
                :src="adjAttachUploadPreview.url"
                controls
                playsinline
                class="max-h-52 w-full rounded bg-black object-contain"
                preload="metadata"
              />
              <iframe
                v-else-if="adjAttachUploadPreview.kind === 'pdf'"
                :src="adjAttachUploadPreview.url"
                class="h-44 w-full rounded border border-slate-200 bg-white"
              />
            </div>
            <NegotiationAttachmentsPanel :attachments="adjAttachments" @remove="removeAdjAttach" />
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="adjOpen = false">取消</el-button>
        <el-button type="primary" :loading="adjSaving" @click="submitAdj">提交</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
:deep(.wh-th-nowrap .cell) {
  white-space: nowrap;
}
.negotiation-quill-host {
  display: block;
  width: 100%;
  min-width: 0;
}
.negotiation-quill-editor-adj {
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
  min-height: 160px;
  border-top: 0 !important;
  border-radius: 0 0 8px 8px;
  border-color: rgb(226 232 240);
}
</style>
