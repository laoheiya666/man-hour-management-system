<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import * as usersApi from '@/api/users'
import { useUiPreferencesStore } from '@/stores/uiPreferences'
import { EMPLOYEE_WORK_HOUR_EXPORT_FIELD_OPTIONS } from '@/api/systemSettings'
import ProfileAvatarSection from '@/components/profile/ProfileAvatarSection.vue'
import ProfileDisplayNameSection from '@/components/profile/ProfileDisplayNameSection.vue'
import ProfilePasswordSection from '@/components/profile/ProfilePasswordSection.vue'

const auth = useAuthStore()
const uiPrefs = useUiPreferencesStore()
const loading = ref(false)
const stats = ref<usersApi.UserMeStats | null>(null)

const whSaving = ref(false)
const whKeys = ref<string[]>([])
const whExportSummaryEnabled = ref(true)
const whExportSummarySaving = ref(false)

function initWhExportFromServer() {
  const u = auth.user
  if (!u) return
  const personal = u.workHourSimpleExportPersonalKeys
  const def = u.workHourSimpleExportDefaultKeys?.length
    ? [...u.workHourSimpleExportDefaultKeys]
    : EMPLOYEE_WORK_HOUR_EXPORT_FIELD_OPTIONS.map((o) => o.key)
  whKeys.value = personal?.length ? [...personal] : [...def]
  whExportSummaryEnabled.value = u.workHourExportSummary !== false
}

async function saveWhExport() {
  whSaving.value = true
  try {
    if (!whKeys.value.length) {
      ElMessage.warning('请至少勾选一项导出列')
      return
    }
    await usersApi.updateMyWorkHourExportColumns(whKeys.value)
    await auth.fetchMe()
    initWhExportFromServer()
    ElMessage.success('导出列设置已保存（仅本账号）')
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '保存失败')
  } finally {
    whSaving.value = false
  }
}

async function resetWhExportToDefault() {
  whSaving.value = true
  try {
    await usersApi.updateMyWorkHourExportColumns([])
    await auth.fetchMe()
    initWhExportFromServer()
    ElMessage.success('已恢复默认导出列')
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  } finally {
    whSaving.value = false
  }
}

async function onWhExportSummaryChange(v: boolean) {
  whExportSummarySaving.value = true
  try {
    await usersApi.updateMyWorkHourExportSummary(v)
    await auth.fetchMe()
    initWhExportFromServer()
    ElMessage.success('导出汇总设置已保存（仅本账号）')
  } catch (e) {
    whExportSummaryEnabled.value = !v
    ElMessage.error(e instanceof Error ? e.message : '保存失败')
  } finally {
    whExportSummarySaving.value = false
  }
}

onMounted(async () => {
  uiPrefs.loadFromStorage()
  loading.value = true
  try {
    await auth.fetchMe()
    initWhExportFromServer()
    stats.value = await usersApi.getMyStats()
  } catch {
    stats.value = null
  } finally {
    loading.value = false
  }
})
</script>

<template>
  <div class="max-w-3xl space-y-6">
    <div class="wh-card p-8">
      <h2 class="text-lg font-semibold text-[#0f172a] mb-6">个人资料</h2>
      <el-skeleton v-if="loading" :rows="6" animated />
      <template v-else>
        <div class="mb-6 rounded-xl border border-slate-200 bg-slate-50/90 p-4">
          <div class="mb-3 text-sm font-medium text-[#0f172a]">头像</div>
          <ProfileAvatarSection />
        </div>

        <ProfileDisplayNameSection />

        <el-descriptions :column="1" border class="!bg-white rounded-lg overflow-hidden mb-6">
          <el-descriptions-item label="用户名">{{ auth.user?.username }}</el-descriptions-item>
          <el-descriptions-item label="当前展示名">{{ auth.user?.displayName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="角色">
            <el-tag type="success" effect="light">{{ auth.user?.role }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="邮箱">{{ auth.user?.email || '—' }}</el-descriptions-item>
          <el-descriptions-item label="部门">{{ auth.user?.department || '—' }}</el-descriptions-item>
        </el-descriptions>

        <ProfilePasswordSection />

        <div class="grid grid-cols-1 sm:grid-cols-3 gap-4">
          <div class="rounded-xl border border-slate-200 bg-gradient-to-br from-sky-50 to-white p-4 text-center">
            <div class="text-xs text-slate-500">发布帖子</div>
            <div class="text-2xl font-bold text-[#0f172a] mt-1">{{ stats?.postsPublished ?? 0 }}</div>
          </div>
          <div class="rounded-xl border border-slate-200 bg-gradient-to-br from-violet-50 to-white p-4 text-center">
            <div class="text-xs text-slate-500">浏览过帖子（去重）</div>
            <div class="text-2xl font-bold text-[#0f172a] mt-1">{{ stats?.postsViewed ?? 0 }}</div>
          </div>
          <div class="rounded-xl border border-slate-200 bg-gradient-to-br from-emerald-50 to-white p-4 text-center">
            <div class="text-xs text-slate-500">帖子被点赞</div>
            <div class="text-2xl font-bold text-[#0f172a] mt-1">{{ stats?.likesReceived ?? 0 }}</div>
          </div>
        </div>

        <div class="rounded-xl border border-slate-200 bg-slate-50/90 p-4 mt-6 space-y-3">
          <div class="text-sm font-medium text-[#0f172a]">我的工时导出（简版列）</div>
          <p class="text-xs text-slate-500 m-0 leading-relaxed">
            「我的工时记录」导出 Excel
            <strong>简版</strong>时使用下列勾选列；仅可选下列字段，与管理员端导出选项无关。
          </p>
          <div class="flex flex-wrap items-center gap-2">
            <el-button type="primary" size="small" :loading="whSaving" @click="saveWhExport">保存导出列</el-button>
            <el-button size="small" :loading="whSaving" @click="resetWhExportToDefault">恢复默认</el-button>
          </div>
          <el-checkbox-group v-model="whKeys" class="flex flex-wrap gap-x-4 gap-y-2">
            <el-checkbox v-for="o in EMPLOYEE_WORK_HOUR_EXPORT_FIELD_OPTIONS" :key="o.key" :label="o.key">
              {{ o.label }}
            </el-checkbox>
          </el-checkbox-group>
          <div class="mt-4 flex flex-wrap items-center justify-between gap-3 rounded-lg border border-slate-200 bg-white/80 px-3 py-2">
            <div>
              <div class="text-sm font-medium text-[#0f172a]">导出 Excel 附带汇总统计</div>
              <p class="text-xs text-slate-500 m-0 mt-0.5">
                控制「我的工时记录」导出<strong>简版/完整版</strong>是否在表格上方显示条数与合计；仅本账号有效，与管理员系统设置无关。
              </p>
            </div>
            <el-switch
              v-model="whExportSummaryEnabled"
              :disabled="whExportSummarySaving"
              active-text="开启"
              inactive-text="关闭"
              @change="onWhExportSummaryChange"
            />
          </div>
          <div class="mt-4 rounded-lg border border-slate-200 bg-white/80 px-3 py-3 space-y-2">
            <div class="text-sm font-medium text-[#0f172a]">工时记录页导出按钮</div>
            <p class="text-xs text-slate-500 m-0 leading-relaxed">
              勾选后，在「我的工时记录」页面显示对应导出入口；设置保存在本浏览器（与通知声音偏好相同）。
            </p>
            <div class="flex flex-col gap-2">
              <el-checkbox
                :model-value="uiPrefs.workHourExportSimpleButtonEnabled"
                @change="
                  (v: string | number | boolean) =>
                    uiPrefs.setWorkHourExportSimpleButtonEnabled(v === true)
                "
              >
                显示「导出 Excel（简版）」
              </el-checkbox>
              <el-checkbox
                :model-value="uiPrefs.workHourExportFullButtonEnabled"
                @change="
                  (v: string | number | boolean) => uiPrefs.setWorkHourExportFullButtonEnabled(v === true)
                "
              >
                显示「导出 Excel（完整版）」
              </el-checkbox>
            </div>
          </div>
        </div>

        <div class="rounded-xl border border-slate-200 bg-slate-50/90 p-4 mt-6">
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
      </template>
      <p class="text-xs text-slate-500 mt-6 mb-0">
        账户来自 <code class="text-[#3b82f6]">GET /api/users/me</code>，论坛统计来自
        <code class="text-[#3b82f6]">GET /api/users/me/stats</code>
      </p>
    </div>
  </div>
</template>
