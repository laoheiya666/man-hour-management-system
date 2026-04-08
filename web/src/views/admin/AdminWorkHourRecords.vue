<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { ArrowDown } from '@element-plus/icons-vue'
import * as workHoursApi from '@/api/workHours'
import type { WorkHourEntry, WorkHourListParams } from '@/api/workHours'
import * as adjApi from '@/api/workHourAdjustments'
import { normalizePage } from '@/utils/pageData'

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

function pickRange(r: string[]): [string | undefined, string | undefined] {
  return r && r.length === 2 ? [r[0], r[1]] : [undefined, undefined]
}

function listParams(): WorkHourListParams {
  const [pf, pt] = pickRange(filters.projectCreatedRange)
  const [af, at] = pickRange(filters.taskAssignedRange)
  const [rf, rt] = pickRange(filters.dateRange)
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

function rowSeq(index: number) {
  return (page.current - 1) * page.size + index + 1
}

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
const adjForm = reactive({ taskId: undefined as number | undefined, newHours: 1 as number, reason: '' })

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

function openAdjustment(row: WorkHourEntry) {
  adjForm.taskId = row.taskId
  adjForm.newHours = Number(row.hours ?? 1)
  adjForm.reason = ''
  adjOpen.value = true
}

async function submitAdj() {
  if (!adjForm.taskId) {
    ElMessage.warning('缺少任务 ID')
    return
  }
  if (!adjForm.reason.trim()) {
    ElMessage.warning('请填写原因')
    return
  }
  adjSaving.value = true
  try {
    await adjApi.createAdjustment({
      taskId: adjForm.taskId,
      newHours: Number(adjForm.newHours),
      reason: adjForm.reason.trim(),
    })
    ElMessage.success('已发起工时调整，请在「工时调整记录」中查看')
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
        <el-input v-model="filters.taskTitle" placeholder="任务名称" clearable class="!w-40" @keyup.enter="searchWh" />
        <el-input v-model="filters.projectTitle" placeholder="项目名称" clearable class="!w-40" @keyup.enter="searchWh" />
        <el-input v-model="filters.assigneeKeyword" placeholder="负责人(用户名)" clearable class="!w-44" @keyup.enter="searchWh" />
        <el-input-number v-model="filters.reworkRound" placeholder="打回次数" :min="0" class="!w-32" controls-position="right" />
      </div>
      <div class="flex flex-wrap gap-2 items-end">
        <el-date-picker
          v-model="filters.projectCreatedRange"
          type="daterange"
          range-separator="至"
          start-placeholder="项目创建起"
          end-placeholder="项目创建止"
          value-format="YYYY-MM-DD"
          class="!w-[280px]"
        />
        <el-date-picker
          v-model="filters.taskAssignedRange"
          type="daterange"
          range-separator="至"
          start-placeholder="任务下发起"
          end-placeholder="任务下发止"
          value-format="YYYY-MM-DD"
          class="!w-[280px]"
        />
        <el-date-picker
          v-model="filters.dateRange"
          type="daterange"
          range-separator="至"
          start-placeholder="记录时间起"
          end-placeholder="记录时间止"
          value-format="YYYY-MM-DD"
          class="!w-[280px]"
        />
      </div>
      <div class="flex flex-wrap gap-2 items-end">
        <el-input-number v-model="filters.hoursMin" placeholder="工时≥" :min="0" :precision="2" :step="0.5" class="!w-32" controls-position="right" />
        <el-input-number v-model="filters.hoursMax" placeholder="工时≤" :min="0" :precision="2" :step="0.5" class="!w-32" controls-position="right" />
        <el-input v-model="filters.remark" placeholder="备注包含" clearable class="!w-48" @keyup.enter="searchWh" />
        <el-button type="primary" @click="searchWh">查询</el-button>
      </div>
    </div>

    <el-table v-loading="loading" :data="displayRows" stripe empty-text="暂无数据">
      <el-table-column label="#" width="56">
        <template #default="{ $index }">
          {{ rowSeq($index) }}
        </template>
      </el-table-column>
      <el-table-column prop="taskId" label="任务ID" width="88" />
      <el-table-column label="任务名称" min-width="140">
        <template #default="{ row }">
          <span class="truncate">{{ row.taskTitle || '—' }}</span>
        </template>
      </el-table-column>
      <el-table-column label="项目名称" min-width="140">
        <template #default="{ row }">
          <span class="truncate">{{ row.projectTitle || '—' }}</span>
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
      <el-table-column label="打回次数" width="88">
        <template #default="{ row }">
          {{ row.reworkRound ?? 0 }}
        </template>
      </el-table-column>
      <el-table-column prop="hours" label="工时(h)" width="88" />
      <el-table-column prop="remark" label="备注" min-width="120" show-overflow-tooltip />
      <el-table-column label="记录时间" width="170">
        <template #default="{ row }">
          {{ fmtDt(row.workDate) }}
        </template>
      </el-table-column>
      <el-table-column label="操作" width="220" fixed="right">
        <template #default="{ row }">
          <el-button type="primary" link @click="openEdit(row)">编辑备注</el-button>
          <el-button type="warning" link @click="openAdjustment(row)">申请调整工时</el-button>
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

    <el-dialog v-model="adjOpen" title="发起工时调整" width="480px" destroy-on-close>
      <el-form label-position="top">
        <el-form-item label="任务 ID" required>
          <el-input-number v-model="adjForm.taskId" :min="1" class="!w-full" controls-position="right" disabled />
        </el-form-item>
        <el-form-item label="新工时（小时）" required>
          <el-input-number v-model="adjForm.newHours" :min="0" :precision="2" class="!w-full" />
        </el-form-item>
        <el-form-item label="原因" required>
          <el-input v-model="adjForm.reason" type="textarea" :rows="4" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="adjOpen = false">取消</el-button>
        <el-button type="primary" :loading="adjSaving" @click="submitAdj">提交</el-button>
      </template>
    </el-dialog>
  </div>
</template>
