<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { ElMessage } from 'element-plus'
import * as tasksApi from '@/api/tasks'
import type { Task } from '@/api/tasks'
import { normalizePage } from '@/utils/pageData'
import { useAuthStore } from '@/stores/auth'
import { useDisplaySettingsStore } from '@/stores/displaySettings'
import { taskStatusLabel, taskStatusTagProps } from '@/utils/taskStatus'

const auth = useAuthStore()
const displaySettings = useDisplaySettingsStore()
const loading = ref(false)
const rows = ref<Task[]>([])
const total = ref(0)
const page = reactive({ current: 1, size: 10 })

function fmtStdHour(v: Task['stdWorkHour']) {
  if (v === undefined || v === null || v === '') return '—'
  return `${v} 小时`
}

async function load() {
  loading.value = true
  try {
    const data = await tasksApi.listTasks({
      page: page.current,
      size: page.size,
      assigneeId: auth.user?.id,
    })
    const n = normalizePage<Task>(data as never)
    rows.value = n.rows
    total.value = n.total
  } catch {
    rows.value = []
    total.value = 0
    ElMessage.warning('无法加载我的任务')
  } finally {
    loading.value = false
  }
}

onMounted(load)

function onPageChange(p: number) {
  page.current = p
  load()
}
</script>

<template>
  <div class="wh-card p-6">
    <h2 class="text-lg font-semibold text-[#0f172a] mb-2">我的任务</h2>
    <p class="text-xs text-slate-500 mb-6">
      「序号」为您个人任务累计编号；数据库 id 与项目 id 不在此展示。详情与接口仍使用内部任务 id（仅用于跳转）。
    </p>
    <el-table v-loading="loading" :data="rows" stripe empty-text="暂无任务">
      <el-table-column label="序号" width="72">
        <template #default="{ row }">{{ row.employeeTaskSeq ?? '—' }}</template>
      </el-table-column>
      <el-table-column prop="title" label="标题" min-width="200" />
      <el-table-column label="状态" width="120">
        <template #default="{ row }">
          <el-tag size="small" v-bind="taskStatusTagProps(row.status, displaySettings.taskStatusUi)">
            {{ taskStatusLabel(row.status) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="项目" min-width="140" show-overflow-tooltip>
        <template #default="{ row }">{{ row.projectName || '—' }}</template>
      </el-table-column>
      <el-table-column label="标准工时" width="110">
        <template #default="{ row }">{{ fmtStdHour(row.stdWorkHour) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="120" fixed="right">
        <template #default="{ row }">
          <RouterLink
            :to="`/employee/task/${row.id}`"
            class="text-indigo-600 hover:underline text-sm font-medium"
          >
            详情
          </RouterLink>
        </template>
      </el-table-column>
    </el-table>
    <div class="flex justify-end mt-4">
      <el-pagination
        background
        layout="total, prev, pager, next"
        :total="total"
        :page-size="page.size"
        :current-page="page.current"
        @current-change="onPageChange"
      />
    </div>
  </div>
</template>
