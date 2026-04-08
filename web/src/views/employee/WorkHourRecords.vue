<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import * as workHoursApi from '@/api/workHours'
import type { WorkHourEntry } from '@/api/workHours'
import * as adjApi from '@/api/workHourAdjustments'
import type { WorkHourAdjustmentRow } from '@/api/workHourAdjustments'
import { normalizePage } from '@/utils/pageData'

const router = useRouter()

const loading = ref(false)
const rows = ref<WorkHourEntry[]>([])
const total = ref(0)
const page = reactive({ current: 1, size: 10 })
const keyword = ref('')
const dateRange = ref<string[]>([])

const reqLoading = ref(false)
const reqRows = ref<WorkHourAdjustmentRow[]>([])
const reqTotal = ref(0)
const reqPage = reactive({ current: 1, size: 10 })

const reqDialog = ref(false)
const reqSaving = ref(false)
const reqForm = reactive({ taskId: undefined as number | undefined, newHours: 1, reason: '' })

async function load() {
  loading.value = true
  try {
    const [from, to] = dateRange.value && dateRange.value.length === 2 ? dateRange.value : [undefined, undefined]
    const data = await workHoursApi.listWorkHours({
      page: page.current,
      size: page.size,
      keyword: keyword.value || undefined,
      createdFrom: from,
      createdTo: to,
    })
    const n = normalizePage<WorkHourEntry>(data as never)
    rows.value = n.rows
    total.value = n.total
  } catch {
    rows.value = []
    total.value = 0
    ElMessage.warning('无法加载工时记录')
  } finally {
    loading.value = false
  }
}

async function loadRequests() {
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
    ElMessage.warning('无法加载工时修改申请')
  } finally {
    reqLoading.value = false
  }
}

onMounted(() => {
  void load()
  void loadRequests()
})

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

function onReqPageChange(p: number) {
  reqPage.current = p
  void loadRequests()
}

function onReqSizeChange(s: number) {
  reqPage.size = s
  reqPage.current = 1
  void loadRequests()
}

function openRequestDialog() {
  reqForm.taskId = undefined
  reqForm.newHours = 1
  reqForm.reason = ''
  reqDialog.value = true
}

async function submitRequest() {
  if (!reqForm.taskId) {
    ElMessage.warning('请填写任务 ID')
    return
  }
  if (!reqForm.reason.trim()) {
    ElMessage.warning('请填写申请原因')
    return
  }
  reqSaving.value = true
  try {
    await adjApi.createEmployeeAdjustmentRequest({
      taskId: reqForm.taskId,
      newHours: Number(reqForm.newHours),
      reason: reqForm.reason.trim(),
    })
    ElMessage.success('已提交申请，请等待管理员审批')
    reqDialog.value = false
    reqPage.current = 1
    await loadRequests()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '提交失败')
  } finally {
    reqSaving.value = false
  }
}

function reqStatusLabel(v: string | undefined) {
  const m: Record<string, string> = {
    PENDING_ADMIN: '待管理员审批',
    PENDING: '待我确认',
    CONFIRMED: '已生效',
    REJECTED: '我已拒绝',
    ADMIN_DECLINED: '管理员已驳回',
  }
  return (v && m[v]) || v || '—'
}

function goConfirmAdjustment(row: WorkHourAdjustmentRow) {
  void router.push(`/employee/submit?adjustment=${row.id}`)
}
</script>

<template>
  <div class="space-y-6">
    <div class="wh-card p-6">
      <h2 class="text-lg font-semibold text-[#0f172a] m-0 mb-2">我的工时记录</h2>
      <p class="text-xs text-slate-500 m-0 mb-4">
        列表仅展示当前登录账号的工时；数据来自任务审核等环节自动落库的记录。
      </p>
      <div class="flex flex-wrap gap-2 mb-4 items-end">
        <el-input v-model="keyword" placeholder="备注关键字" clearable class="!w-48" @keyup.enter="searchWh" />
        <el-date-picker
          v-model="dateRange"
          type="daterange"
          range-separator="至"
          start-placeholder="记录起"
          end-placeholder="记录止"
          value-format="YYYY-MM-DD"
          class="!w-[260px]"
        />
        <el-button type="primary" @click="searchWh">查询</el-button>
      </div>
      <el-table v-loading="loading" :data="rows" stripe empty-text="暂无工时记录">
        <el-table-column prop="id" label="ID" width="72" />
        <el-table-column label="任务" min-width="200">
          <template #default="{ row }">
            <div class="truncate">{{ row.taskTitle || '—' }}</div>
            <span class="text-slate-400 text-xs">#{{ row.taskId }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="workDate" label="日期" width="180" />
        <el-table-column prop="hours" label="工时(h)" width="100" />
        <el-table-column prop="remark" label="备注" min-width="160" show-overflow-tooltip />
      </el-table>
      <div class="flex justify-end mt-4">
        <el-pagination
          background
          layout="total, sizes, prev, pager, next"
          :total="total"
          :page-size="page.size"
          :current-page="page.current"
          :page-sizes="[10, 20, 50, 100]"
          @current-change="onPageChange"
          @size-change="onSizeChange"
        />
      </div>
    </div>

    <div class="wh-card p-6">
      <div class="flex flex-wrap items-center justify-between gap-3 mb-2">
        <h2 class="text-lg font-semibold text-[#0f172a] m-0">我的工时修改申请</h2>
        <el-button type="primary" @click="openRequestDialog">申请修改工时</el-button>
      </div>
      <p class="text-xs text-slate-500 m-0 mb-4">
        仅支持对<strong>已完成</strong>且已有工时记录的任务发起修改；提交后由管理员审批，通过后请在「任务提交 / 待确认工时调整」中确认；也可从通知跳转。
      </p>
      <el-table v-loading="reqLoading" :data="reqRows" stripe empty-text="暂无申请记录">
        <el-table-column prop="id" label="ID" width="72" />
        <el-table-column prop="taskId" label="任务ID" width="88" />
        <el-table-column label="原→新工时" min-width="120">
          <template #default="{ row }">
            {{ row.oldHours ?? '—' }}h → {{ row.newHours ?? '—' }}h
          </template>
        </el-table-column>
        <el-table-column prop="reason" label="原因" min-width="160" show-overflow-tooltip />
        <el-table-column label="状态" width="132">
          <template #default="{ row }">
            {{ reqStatusLabel(row.status) }}
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="申请时间" width="180" />
        <el-table-column label="操作" width="120" fixed="right">
          <template #default="{ row }">
            <el-button
              v-if="row.status === 'PENDING'"
              type="primary"
              link
              @click="goConfirmAdjustment(row)"
            >
              去确认
            </el-button>
            <span v-else class="text-slate-400 text-xs">—</span>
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
          :page-sizes="[10, 20, 50, 100]"
          @current-change="onReqPageChange"
          @size-change="onReqSizeChange"
        />
      </div>
    </div>

    <el-dialog v-model="reqDialog" title="申请修改工时" width="520px" destroy-on-close>
      <el-form label-position="top">
        <el-form-item label="任务 ID（须为已完成且已有工时）" required>
          <el-input-number v-model="reqForm.taskId" :min="1" class="!w-full" controls-position="right" />
        </el-form-item>
        <el-form-item label="希望调整后的工时（小时）" required>
          <el-input-number
            v-model="reqForm.newHours"
            :min="0.1"
            :max="1000"
            :precision="2"
            :step="0.5"
            class="!w-full"
            controls-position="right"
          />
        </el-form-item>
        <el-form-item label="原因说明" required>
          <el-input v-model="reqForm.reason" type="textarea" :rows="4" placeholder="请说明修改工时的原因" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="reqDialog = false">取消</el-button>
        <el-button type="primary" :loading="reqSaving" @click="submitRequest">提交申请</el-button>
      </template>
    </el-dialog>
  </div>
</template>
