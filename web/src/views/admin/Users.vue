<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useListAutoRefresh } from '@/utils/useListAutoRefresh'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Camera } from '@element-plus/icons-vue'
import type { UploadRequestOptions } from 'element-plus'
import * as usersApi from '@/api/users'
import type { BanPreset, User } from '@/api/users'
import { uploadFile } from '@/api/files'
import { normalizePage } from '@/utils/pageData'
import { isElMessageBoxCancel } from '@/utils/elMessageBox'
import { adminListRowSeq } from '@/utils/adminListSeq'
import PreviewAvatar from '@/components/common/PreviewAvatar.vue'
import { useAuthStore } from '@/stores/auth'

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
  /** 自定义显示名（存库）；空表示清除 */
  displayName: '',
  password: '',
  role: 'USER' as string,
  levelScore: 0,
  /** 编辑时头像存储路径或 URL（仅展示与上传回写） */
  avatar: '' as string,
})
const saving = ref(false)
const avatarUploading = ref(false)
const auth = useAuthStore()

const banDialogVisible = ref(false)
const banRow = ref<User | null>(null)
const banPreset = ref<BanPreset>('1d')
const customBanHours = ref(24)
const banSubmitting = ref(false)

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
useListAutoRefresh(load, 20000)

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
  form.displayName = ''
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
  form.displayName = row.customDisplayName ?? ''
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
        displayName: form.displayName.trim(),
      })
      ElMessage.success('已创建')
    } else if (editingId.value != null) {
      const body: Record<string, unknown> = {
        username: form.username.trim(),
        role: form.role,
        levelScore: form.levelScore,
        displayName: form.displayName.trim(),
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

function isSelf(row: User) {
  return auth.user?.id != null && row.id === auth.user.id
}

function openBanDialog(row: User) {
  if (isSelf(row)) {
    ElMessage.warning('不能封禁当前登录账号')
    return
  }
  banRow.value = row
  banPreset.value = '1d'
  customBanHours.value = 24
  banDialogVisible.value = true
}

async function submitBan() {
  if (!banRow.value) return
  banSubmitting.value = true
  try {
    await usersApi.banUser(
      banRow.value.id,
      banPreset.value,
      banPreset.value === 'custom' ? customBanHours.value : undefined,
    )
    ElMessage.success('已设置封禁')
    banDialogVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '封禁失败')
  } finally {
    banSubmitting.value = false
  }
}

async function doUnban(row: User) {
  if (isSelf(row)) {
    ElMessage.warning('不能对当前登录账号操作')
    return
  }
  try {
    await ElMessageBox.confirm(
      `确定解除用户「${row.displayName?.trim() || row.username}」的封禁？`,
      '解封',
      { type: 'warning' },
    )
    await usersApi.unbanUser(row.id)
    ElMessage.success('已解封')
    await load()
  } catch (e: unknown) {
    if (isElMessageBoxCancel(e)) return
    ElMessage.error(e instanceof Error ? e.message : '解封失败')
  }
}

async function remove(row: User) {
  try {
    await ElMessageBox.confirm(`确定删除用户「${row.displayName?.trim() || row.username}」？`, '提示', {
      type: 'warning',
    })
    await usersApi.deleteUser(row.id)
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
          <PreviewAvatar
            :size="36"
            :src="row.avatar"
            :fallback-text="row.displayName?.trim() || row.username || 'U'"
          />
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
      <el-table-column label="账号状态" width="100" align="center">
        <template #default="{ row }">
          <el-tag v-if="row.banned" type="danger" size="small">封禁中</el-tag>
          <el-tag v-else type="success" size="small">正常</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="封禁至" width="168">
        <template #default="{ row }">
          <span v-if="row.bannedUntil" class="text-xs text-slate-600">{{ fmtDateTime(row.bannedUntil) }}</span>
          <span v-else class="text-slate-400">—</span>
        </template>
      </el-table-column>
      <el-table-column label="创建时间" width="172">
        <template #default="{ row }">{{ fmtDateTime(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="修改时间" width="172">
        <template #default="{ row }">{{ fmtDateTime(row.updatedAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="280" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button v-if="!row.banned" link type="warning" :disabled="isSelf(row)" @click="openBanDialog(row)">
            封禁
          </el-button>
          <el-button v-else link type="success" :disabled="isSelf(row)" @click="doUnban(row)">解封</el-button>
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
        <el-form-item label="显示名">
          <el-input
            v-model="form.displayName"
            clearable
            placeholder="可选；与登录名均不可与他人重复"
            maxlength="128"
          />
        </el-form-item>
        <el-form-item v-if="dialogMode === 'create'" label="初始密码">
          <el-input v-model="form.password" type="password" show-password placeholder="默认 123456" />
        </el-form-item>
        <el-form-item v-if="dialogMode === 'edit'" label="新密码">
          <el-input v-model="form.password" type="password" show-password placeholder="留空表示不修改密码" clearable />
        </el-form-item>
        <el-form-item v-if="dialogMode === 'edit'" label="头像">
          <div class="flex flex-wrap items-center gap-3">
            <PreviewAvatar
              :size="64"
              :src="form.avatar"
              :fallback-text="form.displayName?.trim() || form.username || 'U'"
              :previewable="true"
            />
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

    <el-dialog v-model="banDialogVisible" title="封禁账号" width="440px" destroy-on-close @closed="banRow = null">
      <p v-if="banRow" class="text-sm text-slate-600 m-0 mb-3">
        用户：<strong>{{ banRow.displayName?.trim() || banRow.username }}</strong>
        <span v-if="banRow.customDisplayName?.trim()" class="text-slate-500 text-xs ml-1"
          >（登录名 {{ banRow.username }}）</span
        >
      </p>
      <el-form label-position="top">
        <el-form-item label="封禁时长">
          <el-radio-group v-model="banPreset" class="flex flex-col items-start gap-2">
            <el-radio label="1h">1 小时</el-radio>
            <el-radio label="1d">1 天</el-radio>
            <el-radio label="1w">1 周</el-radio>
            <el-radio label="1m">1 个月</el-radio>
            <el-radio label="permanent">永久</el-radio>
            <el-radio label="custom">自定义（小时）</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="banPreset === 'custom'" label="小时数">
          <el-input-number v-model="customBanHours" :min="1" :max="8760" class="!w-full" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="banDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="banSubmitting" @click="submitBan">确定封禁</el-button>
      </template>
    </el-dialog>
  </div>
</template>
