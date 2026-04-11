<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { storeToRefs } from 'pinia'
import { ElMessage, ElMessageBox } from 'element-plus'
import * as notificationsApi from '@/api/notifications'
import type { AppNotification } from '@/api/notifications'
import {
  ANNOUNCEMENT_NOTIFICATION_TYPE,
  FORUM_NOTIFICATION_TYPES,
  employeeNotificationLink,
} from '@/api/notifications'
import { normalizePage } from '@/utils/pageData'
import { useNotificationStore } from '@/stores/notification'

const router = useRouter()
const loading = ref(false)
const rows = ref<AppNotification[]>([])
const total = ref(0)
const page = reactive({ current: 1, size: 15 })
const keyword = ref('')
const readFilter = ref<boolean | undefined>(undefined)
const tabFilter = ref<'task' | 'forum' | 'other'>('task')
const tabCounts = ref({ task: 0, forum: 0, other: 0 })
const notificationStore = useNotificationStore()
const { listRefreshTick } = storeToRefs(notificationStore)

function notifyLinkLabel(n: AppNotification) {
  if (n.type === 'WH_ADJUST') return '前往待确认协商'
  if (n.type === 'WH_ADJUST_DENIED') return '查看申请结果'
  if (n.type === 'WH_ADJUST_DONE') return '查看工时调整'
  if (n.type && FORUM_NOTIFICATION_TYPES.has(n.type)) return '前往论坛'
  if (n.type === ANNOUNCEMENT_NOTIFICATION_TYPE) return '前往公告'
  return '前往任务'
}

function showMarkRead(row: AppNotification) {
  return !row.read
}


async function loadTabCounts() {
  try {
    const d = await notificationsApi.getUnreadCountsByTab()
    tabCounts.value = {
      task: d.task ?? 0,
      forum: d.forum ?? 0,
      other: d.other ?? 0,
    }
  } catch {
    tabCounts.value = { task: 0, forum: 0, other: 0 }
  }
}

async function load() {
  loading.value = true
  try {
    const data = await notificationsApi.listNotifications({
      page: page.current,
      size: page.size,
      keyword: keyword.value || undefined,
      read: readFilter.value,
      tab: tabFilter.value,
    })
    const n = normalizePage<AppNotification>(data as never)
    rows.value = n.rows
    total.value = n.total
  } catch {
    rows.value = []
    total.value = 0
    ElMessage.warning('无法加载通知')
  } finally {
    loading.value = false
  }
}

async function markRead(row: AppNotification) {
  try {
    await notificationsApi.markRead(row.id)
    await load()
    await loadTabCounts()
    await notificationStore.refreshUnreadCount()
  } catch {
    ElMessage.error('操作失败')
  }
}

async function removeRow(row: AppNotification) {
  try {
    await ElMessageBox.confirm('确定要删除这条通知吗？删除后无法恢复。', '删除确认', {
      confirmButtonText: '删除',
      cancelButtonText: '取消',
      type: 'warning',
      confirmButtonClass: 'el-button--danger',
    })
  } catch {
    return
  }
  try {
    await notificationsApi.deleteNotification(row.id)
    ElMessage.success('已删除')
    if (rows.value.length === 1 && page.current > 1) {
      page.current -= 1
    }
    await load()
    await loadTabCounts()
    await notificationStore.refreshUnreadCount()
  } catch (e: unknown) {
    ElMessage.error(e instanceof Error ? e.message : '删除失败')
  }
}

async function goNotify(row: AppNotification) {
  const p = employeeNotificationLink(row)
  if (!p) return
  if (!row.read) {
    try {
      await notificationsApi.markRead(row.id)
      await notificationStore.refreshUnreadCount()
      await loadTabCounts()
      await load()
    } catch {
      /* 仍尝试跳转，避免网络问题阻拦查看待办 */
    }
  }
  await router.push(p)
}

onMounted(() => {
  void loadTabCounts()
  void load()
})

watch(listRefreshTick, () => {
  void loadTabCounts()
  void load()
})

watch(tabFilter, () => {
  page.current = 1
  void load()
})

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

async function markAllReadAll() {
  try {
    const n = await notificationsApi.markAllNotificationsRead()
    ElMessage.success(n > 0 ? `已将 ${n} 条通知标为已读` : '当前没有未读通知')
    await load()
    await loadTabCounts()
    await notificationStore.refreshUnreadCount()
  } catch {
    ElMessage.error('操作失败')
  }
}
</script>

<template>
  <div class="wh-card p-6">
    <div class="flex flex-wrap items-center justify-between gap-4 mb-4">
      <div>
        <h2 class="text-lg font-semibold text-[#0f172a]">通知</h2>
        <p class="text-xs text-slate-500 mt-1">
          默认显示「任务」类；论坛点赞/评论/追评在「论坛」Tab。带角标为当前分类未读数量。
        </p>
      </div>
      <div class="flex flex-wrap gap-2 items-center">
        <el-input v-model="keyword" placeholder="标题/内容" clearable class="!w-40" @keyup.enter="search" />
        <el-select v-model="readFilter" placeholder="已读状态" clearable class="!w-28" @change="search">
          <el-option label="未读" :value="false" />
          <el-option label="已读" :value="true" />
        </el-select>
        <el-button type="primary" @click="search">查询</el-button>
        <el-button type="success" plain @click="markAllReadAll">一键已读</el-button>
      </div>
    </div>

    <el-radio-group v-model="tabFilter" class="mb-4 flex flex-wrap gap-1">
      <el-badge :value="tabCounts.task" :hidden="tabCounts.task === 0" class="mr-2">
        <el-radio-button value="task">任务与工时</el-radio-button>
      </el-badge>
      <el-badge :value="tabCounts.forum" :hidden="tabCounts.forum === 0" class="mr-2">
        <el-radio-button value="forum">论坛互动</el-radio-button>
      </el-badge>
      <el-badge :value="tabCounts.other" :hidden="tabCounts.other === 0">
        <el-radio-button value="other">其它</el-radio-button>
      </el-badge>
    </el-radio-group>

    <el-table v-loading="loading" :data="rows" stripe empty-text="暂无通知">
      <el-table-column label="标题" min-width="220">
        <template #default="{ row }">
          <div class="flex flex-col gap-1">
            <span class="font-medium text-[#0f172a]">{{ row.title }}</span>
            <p v-if="row.content" class="text-xs text-slate-500 line-clamp-2 m-0">{{ row.content }}</p>
            <span v-if="row.type" class="text-[11px] text-slate-400">{{ row.type }}</span>
          </div>
        </template>
      </el-table-column>
      <el-table-column prop="read" label="状态" width="100">
        <template #default="{ row }">
          <el-tag :type="row.read ? 'info' : 'success'" effect="plain">{{ row.read ? '已读' : '未读' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="300" fixed="right">
        <template #default="{ row }">
          <div class="flex flex-wrap gap-1 items-center">
            <el-button v-if="employeeNotificationLink(row)" type="primary" link @click="goNotify(row)">
              {{ notifyLinkLabel(row) }}
            </el-button>
            <el-button v-if="showMarkRead(row)" link type="primary" @click="markRead(row)">标记已读</el-button>
            <el-button link type="danger" @click="removeRow(row)">删除</el-button>
          </div>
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
  </div>
</template>
