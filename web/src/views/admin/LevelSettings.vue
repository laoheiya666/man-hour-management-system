<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useListAutoRefresh } from '@/utils/useListAutoRefresh'
import { ElMessage, ElMessageBox } from 'element-plus'
import { RouterLink } from 'vue-router'
import * as levelTierApi from '@/api/levelTiers'
import type { LevelTier } from '@/api/levelTiers'
import { useUiPreferencesStore } from '@/stores/uiPreferences'
import { isElMessageBoxCancel } from '@/utils/elMessageBox'

const uiPrefs = useUiPreferencesStore()
const loading = ref(false)
const rows = ref<LevelTier[]>([])

const dialogVisible = ref(false)
const dialogMode = ref<'create' | 'edit'>('create')
const editingId = ref<number | null>(null)
const form = reactive({
  sortOrder: 0,
  label: '',
  bandMin: 0,
  bandMax: 9,
})
const saving = ref(false)

async function load() {
  loading.value = true
  try {
    rows.value = await levelTierApi.listLevelTiersAll()
  } catch {
    rows.value = []
    ElMessage.warning('无法加载等级档')
  } finally {
    loading.value = false
  }
}

function openCreate() {
  dialogMode.value = 'create'
  editingId.value = null
  form.sortOrder = rows.value.length ? Math.max(...rows.value.map((r) => r.sortOrder)) + 1 : 0
  form.label = ''
  form.bandMin = 0
  form.bandMax = 9
  dialogVisible.value = true
}

function openEdit(row: LevelTier) {
  dialogMode.value = 'edit'
  editingId.value = row.id
  form.sortOrder = row.sortOrder
  form.label = row.label
  form.bandMin = row.bandMin
  form.bandMax = row.bandMax
  dialogVisible.value = true
}

async function save() {
  if (!form.label.trim()) {
    ElMessage.warning('请填写头衔名称')
    return
  }
  if (form.bandMin > form.bandMax) {
    ElMessage.warning('分数下限不能大于上限')
    return
  }
  saving.value = true
  try {
    if (dialogMode.value === 'create') {
      await levelTierApi.createLevelTier({
        sortOrder: form.sortOrder,
        label: form.label.trim(),
        bandMin: form.bandMin,
        bandMax: form.bandMax,
      })
      ElMessage.success('已添加')
    } else if (editingId.value != null) {
      await levelTierApi.updateLevelTier(editingId.value, {
        sortOrder: form.sortOrder,
        label: form.label.trim(),
        bandMin: form.bandMin,
        bandMax: form.bandMax,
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

async function remove(row: LevelTier) {
  try {
    await ElMessageBox.confirm(`确定删除「${row.label}」？关联项目仍保留已存的最低分数值。`, '提示', { type: 'warning' })
    await levelTierApi.deleteLevelTier(row.id)
    ElMessage.success('已删除')
    await load()
  } catch (e: unknown) {
    if (isElMessageBoxCancel(e)) return
    ElMessage.error(e instanceof Error ? e.message : '删除失败')
  }
}

onMounted(() => {
  uiPrefs.loadFromStorage()
  void load()
})
useListAutoRefresh(load, 30000)
</script>

<template>
  <div class="wh-card p-8 max-w-4xl">
    <div class="flex flex-wrap items-center justify-between gap-4 mb-6">
      <div>
        <h2 class="text-lg font-semibold text-[#0f172a]">等级头衔配置</h2>
        <p class="text-sm text-slate-500 mt-1">
          配置用户「等级分」区间与头衔名称；创建项目时「等级下限」按此处档位选择（选项值为该档
          <code class="text-xs">band_min</code>
          ，即项目要求员工最低等级分）。员工头衔按分数落入区间映射。修改用户分数请在
          <RouterLink to="/admin/users" class="text-indigo-600 hover:underline">用户管理</RouterLink>
          。
        </p>
      </div>
      <el-button type="success" @click="openCreate">新增档位</el-button>
    </div>

    <el-table v-loading="loading" :data="rows" stripe border empty-text="暂无数据">
      <el-table-column label="序列" width="72" align="center">
        <template #default="{ $index }">{{ $index + 1 }}</template>
      </el-table-column>
      <el-table-column prop="id" label="档位ID" width="88" />
      <el-table-column prop="sortOrder" label="排序" width="88" />
      <el-table-column prop="label" label="头衔" width="120" />
      <el-table-column label="用户分数段（含）" min-width="160">
        <template #default="{ row }">{{ row.bandMin }} – {{ row.bandMax }}</template>
      </el-table-column>
      <el-table-column label="项目「等级下限」选项值" min-width="200">
        <template #default="{ row }">
          选此项时项目 stored 最低分 = <strong>{{ row.bandMin }}</strong>（与任务分配校验一致）
        </template>
      </el-table-column>
      <el-table-column label="操作" width="160" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button link type="danger" @click="remove(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-divider content-position="left">偏好设置</el-divider>

    <div class="rounded-xl border border-slate-200 bg-slate-50/90 p-4 mb-6 max-w-xl">
      <div class="flex flex-wrap items-center justify-between gap-4">
        <div>
          <div class="text-sm font-medium text-[#0f172a]">通知声音提醒</div>
          <p class="text-xs text-slate-500 mt-1 mb-0">
            默认开启。关闭后，收到新通知时不再播放提示音（仅本浏览器记住）。
          </p>
        </div>
        <el-switch
          :model-value="uiPrefs.notificationSoundEnabled"
          @change="(v: boolean) => uiPrefs.setNotificationSoundEnabled(v)"
        />
      </div>
    </div>

    <el-divider />

    <p class="text-sm text-slate-600">
      任务审核通过时系统会为员工增加少量等级分（见后端任务服务）。除管理员改分外，注册账号也会带初始等级分。
    </p>

    <el-dialog
      v-model="dialogVisible"
      :title="dialogMode === 'create' ? '新增等级档' : '编辑等级档'"
      width="480px"
      destroy-on-close
    >
      <el-form label-position="top">
        <el-form-item label="排序（越小越靠前）">
          <el-input-number v-model="form.sortOrder" :min="0" :max="999" class="!w-full" />
        </el-form-item>
        <el-form-item label="头衔名称" required>
          <el-input v-model="form.label" placeholder="如：初级、中级" />
        </el-form-item>
        <el-form-item label="用户分数下限（含）" required>
          <el-input-number v-model="form.bandMin" :min="0" :max="100" class="!w-full" />
        </el-form-item>
        <el-form-item label="用户分数上限（含）" required>
          <el-input-number v-model="form.bandMax" :min="0" :max="100" class="!w-full" />
        </el-form-item>
        <p class="text-xs text-slate-500">
          同一「用户分数下限」在全表须唯一；创建项目选该档时，保存的最低分 = 下限值。
        </p>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>
