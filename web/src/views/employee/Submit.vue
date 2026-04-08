<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { RouterLink } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { listPendingAdjustments, respondAdjustment } from '@/api/workHourAdjustments'
import type { WorkHourAdjustmentRow } from '@/api/workHourAdjustments'
import { normalizePage } from '@/utils/pageData'

const route = useRoute()
const loadingAdj = ref(false)
const adjustments = ref<WorkHourAdjustmentRow[]>([])
const busyId = ref<number | null>(null)

async function loadAdjustments() {
  loadingAdj.value = true
  try {
    const data = await listPendingAdjustments({ page: 1, size: 50 })
    const n = normalizePage<WorkHourAdjustmentRow>(data as never)
    adjustments.value = n.rows
  } catch {
    adjustments.value = []
    ElMessage.warning('无法加载待确认工时调整')
  } finally {
    loadingAdj.value = false
  }
}

async function onConfirm(row: WorkHourAdjustmentRow, ok: boolean) {
  const tip = ok
    ? `确认接受工时调整？将把该任务对应工时自 ${row.oldHours} 小时调整为 ${row.newHours} 小时。若任务仍在进行中，须您在此确认后，后续审核通过入账时才按新工时写入。`
    : '拒绝该调整？拒绝后仍保持当前已入账工时，可继续执行任务。'
  try {
    await ElMessageBox.confirm(tip, '工时调整', { type: 'warning' })
  } catch {
    return
  }
  busyId.value = row.id
  try {
    await respondAdjustment(row.id, ok)
    ElMessage.success(ok ? '已确认' : '已拒绝')
    await loadAdjustments()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  } finally {
    busyId.value = null
  }
}

function statusLabel(s?: string) {
  if (!s) return '—'
  const m: Record<string, string> = {
    PENDING: '待您确认',
    CONFIRMED: '已确认',
    REJECTED: '已拒绝',
  }
  return m[s] || s
}

watch(
  () => route.query.adjustment,
  () => loadAdjustments(),
)

onMounted(() => {
  void loadAdjustments()
})
</script>

<template>
  <div class="space-y-6 max-w-3xl">
    <div class="wh-card p-8">
      <h2 class="text-lg font-semibold text-[#0f172a] mb-4">填报工时</h2>
      <p class="text-slate-600 leading-relaxed mb-4">
        本系统工时以<strong>任务审核通过</strong>后自动计入为准：管理员审核通过任务时，会根据任务起止时间计算并写入工时记录，无需在此页面手工填报项目工时。
      </p>
      <p class="text-slate-600 leading-relaxed mb-6">
        请前往
        <RouterLink to="/employee/my-tasks" class="text-indigo-600 font-medium hover:underline">我的任务</RouterLink>
        接受任务、上传交付物并提交审核；审核通过后可在「工时」相关页面查看记录。
      </p>
      <el-alert type="info" show-icon :closable="false" title="若任务被打回或需延期，请在任务详情中处理。" />
    </div>

    <div class="wh-card p-6">
      <h3 class="text-base font-semibold text-[#0f172a] mb-1">待确认的工时调整</h3>
      <p class="text-xs text-slate-500 mb-4">
        管理员发起修改某条任务对应工时时，会在此列出；您确认或拒绝后方可生效。通知内「确认工时调整」也会跳转本页（可带
        <code class="text-xs">?adjustment=id</code>）。
      </p>
      <el-table v-loading="loadingAdj" :data="adjustments" stripe empty-text="暂无待确认调整">
        <el-table-column prop="id" label="#" width="64" />
        <el-table-column prop="taskId" label="任务 ID" width="88" />
        <el-table-column label="原→新工时" width="120">
          <template #default="{ row }">{{ row.oldHours }} → {{ row.newHours }}</template>
        </el-table-column>
        <el-table-column prop="reason" label="原因" min-width="160" show-overflow-tooltip />
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag size="small" effect="plain">{{ statusLabel(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="160" fixed="right">
          <template #default="{ row }">
            <el-button
              link
              type="success"
              :loading="busyId === row.id"
              @click="onConfirm(row, true)"
            >
              确认
            </el-button>
            <el-button
              link
              type="danger"
              :loading="busyId === row.id"
              @click="onConfirm(row, false)"
            >
              拒绝
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>
  </div>
</template>
