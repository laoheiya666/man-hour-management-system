<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Camera } from '@element-plus/icons-vue'
import type { UploadRequestOptions } from 'element-plus'
import * as usersApi from '@/api/users'
import type { User } from '@/api/users'
import { uploadFile } from '@/api/files'
import { normalizePage } from '@/utils/pageData'
import { adminListRowSeq } from '@/utils/adminListSeq'
import { resolveFileUrl } from '@/utils/fileUrl'

const loading = ref(false)
const rows = ref<User[]>([])
const total = ref(0)
const page = reactive({ current: 1, size: 20 })
const keyword = ref('')
const roleFilter = ref<string | undefined>(undefined)

const dialogVisible = ref(false)
const dialogMode = ref<'create' | 'edit'>('create')
const editingId = ref<number | null>(null)
const form = reactive({
  username: '',
  password: '',
  role: 'USER' as string,
  levelScore: 0,
  /** 编辑时头像存储路径或 URL（仅展示与上传回写） */
  avatar: '' as string,
})
const saving = ref(false)
const avatarUploading = ref(false)

const editAvatarSrc = computed(() => {
  const a = form.avatar?.trim()
  if (!a) return undefined
  return resolveFileUrl(a) || undefined
})

async function load() {
  loading.value = true
  try {
    const data = await usersApi.listUsers({
      page: page.current,
      size: page.size,
      keyword: keyword.value || undefined,
      role: roleFilter.value,
    })
    const n = normalizePage<User>(data as never)
    rows.value = n.rows
    total.value = n.total
  } catch {
    rows.value = []
    total.value = 0
    ElMessage.warning('无法加载用户列表')
  } finally {
    loading.value = false
  }
}

onMounted(load)

function onPageChange(p: number) {
  page.current = p
  load()
}

function onSizeChange(s: number) {
  page.size = s
  page.current = 1
  load()
}

function search() {
  page.current = 1
  load()
}

function openCreate() {
  dialogMode.value = 'create'
  editingId.value = null
  form.username = ''
  form.password = '123456'
  form.role = 'USER'
  form.levelScore = 10
  form.avatar = ''
  dialogVisible.value = true
}

function openEdit(row: User) {
  dialogMode.value = 'edit'
  editingId.value = row.id
  form.username = row.username
  form.password = ''
  form.role = row.role
  form.levelScore = row.levelScore ?? 0
  form.avatar = row.avatar?.trim() ? String(row.avatar) : ''
  dialogVisible.value = true
}

async function onAdminAvatarRequest(opt: UploadRequestOptions) {
  if (editingId.value == null) {
    ElMessage.warning('请先保存用户后再试')
    return
  }
  const raw = opt.file as File
  if (!raw) return
  avatarUploading.value = true
  try {
    const res = await uploadFile(raw)
    let urlToSave = (res.url && res.url.trim()) || ''
    if (!urlToSave && res.objectKey) {
      urlToSave = `/api/files/public?k=${encodeURIComponent(res.objectKey)}`
    }
    if (!urlToSave) {
      throw new Error('上传未返回访问地址')
    }
    await usersApi.updateUserAvatar(editingId.value, urlToSave)
    form.avatar = urlToSave
    await load()
    ElMessage.success('头像已更新')
    opt.onSuccess?.(res as never)
  } catch (e: unknown) {
    ElMessage.error(e instanceof Error ? e.message : '上传失败')
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    opt.onError?.(e as any)
  } finally {
    avatarUploading.value = false
  }
}

async function save() {
  if (!form.username.trim()) {
    ElMessage.warning('请输入用户名')
    return
  }
  saving.value = true
  try {
    if (dialogMode.value === 'create') {
      await usersApi.createUser({
        username: form.username,
        password: form.password || '123456',
        role: form.role,
        levelScore: form.levelScore,
      })
      ElMessage.success('已创建')
    } else if (editingId.value != null) {
      const body: Record<string, unknown> = {
        username: form.username.trim(),
        role: form.role,
        levelScore: form.levelScore,
      }
      if (form.password.trim()) {
        body.password = form.password.trim()
      }
      await usersApi.updateUser(editingId.value, body as never)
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

function fmtDateTime(s?: string | null) {
  if (!s) return '—'
  return String(s).replace('T', ' ').replace(/\.\d+$/, '').trim()
}

async function remove(row: User) {
  try {
    await ElMessageBox.confirm(`确定删除用户「${row.username}」？`, '提示', { type: 'warning' })
    await usersApi.deleteUser(row.id)
    ElMessage.success('已删除')
    await load()
  } catch {
    /* cancel */
  }
}
</script>

<template>
  <div class="wh-card p-6">
    <div class="flex flex-wrap items-center justify-between gap-4 mb-4">
      <h2 class="text-lg font-semibold text-[#0f172a] m-0">用户管理</h2>
      <el-button type="success" @click="openCreate">新建用户</el-button>
    </div>
    <div class="flex flex-wrap gap-2 items-center mb-6">
      <el-input v-model="keyword" placeholder="用户名" clearable class="!w-40" @keyup.enter="search" />
      <el-select v-model="roleFilter" placeholder="角色" clearable class="!w-32" @change="search">
        <el-option label="ADMIN" value="ADMIN" />
        <el-option label="USER" value="USER" />
      </el-select>
      <el-button type="primary" @click="search">查询</el-button>
    </div>
    <el-table v-loading="loading" :data="rows" stripe empty-text="暂无数据">
      <el-table-column label="序列" width="72" align="center">
        <template #default="{ $index }">{{ adminListRowSeq(page.current, page.size, $index) }}</template>
      </el-table-column>
      <el-table-column prop="id" label="用户ID" width="88" />
      <el-table-column label="头像" width="72" align="center">
        <template #default="{ row }">
          <el-avatar :size="36" :src="row.avatar ? resolveFileUrl(row.avatar) : undefined" class="!bg-slate-200">
            {{ row.username?.[0] || 'U' }}
          </el-avatar>
        </template>
      </el-table-column>
      <el-table-column prop="username" label="用户名" min-width="140" />
      <el-table-column prop="displayName" label="显示名" width="120" />
      <el-table-column label="等级分" width="100">
        <template #default="{ row }">{{ row.levelScore ?? '—' }}</template>
      </el-table-column>
      <el-table-column prop="levelLabel" label="等级" width="100" />
      <el-table-column prop="role" label="角色" width="120">
        <template #default="{ row }">
          <el-tag :type="row.role === 'ADMIN' ? 'danger' : 'success'" effect="light">{{ row.role }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="创建时间" width="172">
        <template #default="{ row }">{{ fmtDateTime(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="修改时间" width="172">
        <template #default="{ row }">{{ fmtDateTime(row.updatedAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="200" fixed="right">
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
        :page-sizes="[10, 20, 15, 50, 100]"
        @current-change="onPageChange"
        @size-change="onSizeChange"
      />
    </div>

    <el-dialog
      v-model="dialogVisible"
      :title="dialogMode === 'create' ? '新建用户' : '编辑用户'"
      width="480px"
      destroy-on-close
    >
      <el-form label-position="top">
        <el-form-item label="用户名" required>
          <el-input v-model="form.username" placeholder="登录用户名" />
        </el-form-item>
        <el-form-item v-if="dialogMode === 'create'" label="初始密码">
          <el-input v-model="form.password" type="password" show-password placeholder="默认 123456" />
        </el-form-item>
        <el-form-item v-if="dialogMode === 'edit'" label="新密码">
          <el-input v-model="form.password" type="password" show-password placeholder="留空表示不修改密码" clearable />
        </el-form-item>
        <el-form-item v-if="dialogMode === 'edit'" label="头像">
          <div class="flex flex-wrap items-center gap-3">
            <el-avatar :size="64" :src="editAvatarSrc" class="!bg-slate-200">
              {{ form.username?.[0] || 'U' }}
            </el-avatar>
            <div class="flex flex-col gap-1">
              <el-upload
                :show-file-list="false"
                :http-request="onAdminAvatarRequest"
                :disabled="avatarUploading"
              >
                <el-button type="primary" plain :loading="avatarUploading" :icon="Camera">上传头像</el-button>
              </el-upload>
              <span class="text-xs text-slate-500">任意文件均可上传为头像 URL；非图片可能无法在圆框内预览。保存前即生效。</span>
            </div>
          </div>
        </el-form-item>
        <el-form-item label="角色">
          <el-select v-model="form.role" class="!w-full">
            <el-option label="USER" value="USER" />
            <el-option label="ADMIN" value="ADMIN" />
          </el-select>
        </el-form-item>
        <el-form-item label="等级分 levelScore">
          <el-input-number v-model="form.levelScore" :min="0" :max="100" class="!w-full" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>
