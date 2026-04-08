<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import * as adjApi from '@/api/workHourAdjustments'
import type { WorkHourAdjustmentRow } from '@/api/workHourAdjustments'
import { normalizePage } from '@/utils/pageData'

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

async function loadAdjustments() {
  adjLoading.value = true
  try {
    const data = await adjApi.listAdjustmentsAdmin({
      page: adjPage.current,
      size: adjPage.size,
      status: adjFilters.status || undefined,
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

onMounted(() => void loadAdjustments())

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
  }
  return (v && m[v]) || v || '—'
}

async function approveEmployeeAdjustment(row: WorkHourAdjustmentRow) {
  try {
    await ElMessageBox.confirm('确认通过该员工的工时修改申请？通过后员工将收到待确认调整通知。', '审批', {
      type: 'warning',
    })
    await adjApi.adminReviewEmployeeAdjustment(row.id, true)
    ElMessage.success('已通过')
    await loadAdjustments()
  } catch (e) {
    if (e === 'cancel' || e === 'close') return
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  }
}

async function declineEmployeeAdjustment(row: WorkHourAdjustmentRow) {
  try {
    const { value } = await ElMessageBox.prompt('驳回原因（可选，将通知员工）', '驳回申请', {
      confirmButtonText: '确定驳回',
      cancelButtonText: '取消',
      inputType: 'textarea',
      inputPlaceholder: '可留空',
    })
    const declineReason = value?.trim() || undefined
    await adjApi.adminReviewEmployeeAdjustment(row.id, false, declineReason)
    ElMessage.success('已驳回')
    await loadAdjustments()
  } catch (e) {
    if (e === 'cancel' || e === 'close') return
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  }
}
</script>

<template>
  <div class="wh-card p-6">
    <h2 class="text-lg font-semibold text-[#0f172a] m-0 mb-4">工时调整记录</h2>
    <p class="text-xs text-slate-500 m-0 mb-4">
      汇总所有工时调整：员工申请修改工时、管理员从任务详情或「工时记录」发起的调整均会显示在此。管理员对已审核任务发起修改时，员工在「待确认的工时调整」中确认后生效。
    </p>
    <div class="flex flex-wrap gap-2 mb-4">
      <el-select v-model="adjFilters.status" placeholder="状态" clearable class="!w-44" @change="searchAdj">
        <el-option label="待员工确认" value="PENDING" />
        <el-option label="待管理员审批" value="PENDING_ADMIN" />
        <el-option label="已确认" value="CONFIRMED" />
        <el-option label="员工已拒绝" value="REJECTED" />
        <el-option label="管理员已驳回" value="ADMIN_DECLINED" />
      </el-select>
      <el-input-number v-model="adjFilters.taskId" placeholder="任务ID" :min="1" class="!w-32" controls-position="right" />
      <el-input-number v-model="adjFilters.userId" placeholder="用户ID" :min="1" class="!w-32" controls-position="right" />
      <el-input v-model="adjFilters.keyword" placeholder="原因关键字" clearable class="!w-36" @keyup.enter="searchAdj" />
      <el-button type="primary" @click="searchAdj">查询</el-button>
    </div>
    <el-table v-loading="adjLoading" :data="adjRows" stripe empty-text="暂无">
      <el-table-column prop="id" label="ID" width="72" />
      <el-table-column prop="taskId" label="任务" width="88" />
      <el-table-column prop="userId" label="用户" width="88" />
      <el-table-column prop="oldHours" label="原工时" width="88" />
      <el-table-column prop="newHours" label="新工时" width="88" />
      <el-table-column label="发起方" width="112">
        <template #default="{ row }">
          {{ adjInitiatorLabel(row.initiator) }}
        </template>
      </el-table-column>
      <el-table-column label="状态" width="132">
        <template #default="{ row }">
          {{ adjStatusLabel(row.status) }}
        </template>
      </el-table-column>
      <el-table-column prop="reason" label="原因" min-width="160" show-overflow-tooltip />
      <el-table-column prop="createdAt" label="时间" width="180" />
      <el-table-column label="操作" width="160" fixed="right">
        <template #default="{ row }">
          <template v-if="row.status === 'PENDING_ADMIN'">
            <el-button type="success" link @click="approveEmployeeAdjustment(row)">通过</el-button>
            <el-button type="danger" link @click="declineEmployeeAdjustment(row)">驳回</el-button>
          </template>
          <span v-else class="text-slate-400 text-xs">—</span>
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
  </div>
</template>
