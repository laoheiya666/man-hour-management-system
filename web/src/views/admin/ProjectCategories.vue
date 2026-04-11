<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useListAutoRefresh } from '@/utils/useListAutoRefresh'
import { ElMessage, ElMessageBox } from 'element-plus'
import * as catApi from '@/api/projectCategories'
import type { ProjectCategory } from '@/api/projectCategories'
import { normalizePage } from '@/utils/pageData'
import { adminListRowSeq } from '@/utils/adminListSeq'
import { isElMessageBoxCancel } from '@/utils/elMessageBox'

const loading = ref(false)
const rows = ref<ProjectCategory[]>([])
const total = ref(0)
const page = reactive({ current: 1, size: 15 })
const keyword = ref('')

const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const form = reactive({
  name: '',
  defaultStdHours: 0 as number,
  sortOrder: 0,
  isOther: false,
})
const saving = ref(false)

async function load() {
  loading.value = true
  try {
    const data = await catApi.listProjectCategories({
      page: page.current,
      size: page.size,
      keyword: keyword.value || undefined,
    })
    const n = normalizePage<ProjectCategory>(data as never)
    rows.value = n.rows
    total.value = n.total
  } catch {
    rows.value = []
    total.value = 0
    ElMessage.warning('无法加载分类')
  } finally {
    loading.value = false
  }
}

onMounted(load)
useListAutoRefresh(load, 30000)

function onPageChange(p: number) {
  page.current = p
  load()
}

function onSizeChange(s: number) {
  page.size = s
  page.current = 1
  load()
}

function openCreate() {
  editingId.value = null
  form.name = ''
  form.defaultStdHours = 0
  form.sortOrder = 0
  form.isOther = false
  dialogVisible.value = true
}

function openEdit(row: ProjectCategory) {
  editingId.value = row.id
  form.name = row.name
  form.defaultStdHours = Number(row.defaultStdHours ?? 0)
  form.sortOrder = row.sortOrder ?? 0
  form.isOther = !!row.isOther
  dialogVisible.value = true
}

async function save() {
  if (!form.name.trim()) {
    ElMessage.warning('请填写分类名称')
    return
  }
  saving.value = true
  try {
    if (editingId.value == null) {
      await catApi.createProjectCategory({
        name: form.name,
        defaultStdHours: form.defaultStdHours,
        sortOrder: form.sortOrder,
        isOther: form.isOther,
      })
      ElMessage.success('已创建')
    } else {
      await catApi.updateProjectCategory(editingId.value, {
        name: form.name,
        defaultStdHours: form.defaultStdHours,
        sortOrder: form.sortOrder,
        isOther: form.isOther,
      })
      ElMessage.success('已保存')
    }
    dialogVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '保存失败')
  } finally {
    saving.value = false
  }
}

async function remove(row: ProjectCategory) {
  try {
    await ElMessageBox.confirm(`删除分类「${row.name}」？（若项目仍引用可能失败）`, '提示', { type: 'warning' })
    await catApi.deleteProjectCategory(row.id)
    ElMessage.success('已删除')
    await load()
  } catch (e: unknown) {
    if (isElMessageBoxCancel(e)) return
    ElMessage.error(e instanceof Error ? e.message : '删除失败')
  }
}
</script>

<template>
  <div class="wh-card p-6">
    <div class="flex flex-wrap items-center justify-between gap-4 mb-6">
      <h2 class="text-lg font-semibold text-[#0f172a]">项目分类与标准工时</h2>
      <div class="flex flex-wrap gap-2">
        <el-input v-model="keyword" placeholder="名称" clearable class="!w-44" @clear="load" @keyup.enter="load" />
        <el-button type="primary" @click="() => { page.current = 1; load() }">查询</el-button>
        <el-button type="success" @click="openCreate">新建分类</el-button>
      </div>
    </div>
    <p class="text-sm text-slate-600 mb-4">
      默认含「其他项目」（标准工时 0，可勾选「其他」后在创建项目时自行填写工时）。分类用于新建项目时下拉选择与预填标准工时。
    </p>
    <el-table v-loading="loading" :data="rows" stripe empty-text="暂无数据">
      <el-table-column label="序列" width="72" align="center">
        <template #default="{ $index }">{{ adminListRowSeq(page.current, page.size, $index) }}</template>
      </el-table-column>
      <el-table-column prop="id" label="分类ID" width="88" />
      <el-table-column prop="name" label="名称" min-width="140" />
      <el-table-column label="默认标准工时" width="120">
        <template #default="{ row }">{{ row.defaultStdHours ?? '—' }}</template>
      </el-table-column>
      <el-table-column label="排序" width="80">
        <template #default="{ row }">{{ row.sortOrder ?? '—' }}</template>
      </el-table-column>
      <el-table-column label="其他类" width="88">
        <template #default="{ row }">
          <el-tag v-if="row.isOther" type="warning" size="small">其他</el-tag>
          <span v-else>—</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="160" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button link type="danger" @click="remove(row)">删除</el-button>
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

    <el-dialog v-model="dialogVisible" :title="editingId == null ? '新建分类' : '编辑分类'" width="480px" destroy-on-close>
      <el-form label-position="top">
        <el-form-item label="名称" required>
          <el-input v-model="form.name" placeholder="分类名称" />
        </el-form-item>
        <el-form-item label="默认标准工时">
          <el-input-number v-model="form.defaultStdHours" :min="0" :precision="2" class="!w-full" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sortOrder" :min="0" class="!w-full" />
        </el-form-item>
        <el-form-item label="视为「其他」类（创建项目时可自定义工时）">
          <el-switch v-model="form.isOther" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>
