<script setup lang="ts">
import { computed, onMounted, onBeforeUnmount } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  FolderOpened,
  List,
  UserFilled,
  User,
  Clock,
  Document,
  ChatDotRound,
  Bell,
  Setting,
  Odometer,
  CollectionTag,
  SetUp,
} from '@element-plus/icons-vue'
import { resolveFileUrl } from '@/utils/fileUrl'
import { useAuthStore } from '@/stores/auth'
import { useNotificationStore } from '@/stores/notification'
import { useDisplaySettingsStore } from '@/stores/displaySettings'
import { unlockNotificationSoundFromUserGesture } from '@/utils/notificationSound'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const notificationStore = useNotificationStore()
const displaySettingsStore = useDisplaySettingsStore()

let notifyPoll: ReturnType<typeof setInterval> | null = null

onMounted(() => {
  void displaySettingsStore.ensureLoaded()
  void notificationStore.refreshUnreadCount()
  notifyPoll = setInterval(() => {
    void notificationStore.refreshUnreadCount()
    notificationStore.bumpNotificationListRefresh()
  }, 5000)
})

onBeforeUnmount(() => {
  if (notifyPoll != null) clearInterval(notifyPoll)
})

const active = computed(() => route.path)

const pageTitle = computed(() => {
  const withTitle = route.matched.filter((r) => r.meta && r.meta.title)
  const last = withTitle[withTitle.length - 1]
  return (last?.meta?.title as string) || (route.meta.title as string) || '管理后台'
})

function onSidebarMenuSelect() {
  unlockNotificationSoundFromUserGesture()
}

function go(path: string) {
  unlockNotificationSoundFromUserGesture()
  router.push(path)
}

async function onBellClick() {
  unlockNotificationSoundFromUserGesture()
  await notificationStore.refreshUnreadCount()
  notificationStore.bumpNotificationListRefresh()
  await router.push('/admin/notifications')
}

function logout() {
  auth.clearSession()
  router.replace('/login')
}

const menuBeforeHours = [
  { path: '/admin/dashboard', title: '控制台', icon: Odometer },
  { path: '/admin/projects', title: '项目', icon: FolderOpened },
  { path: '/admin/tasks', title: '任务', icon: List },
]

const headerAvatarSrc = computed(() => {
  const a = auth.user?.avatar
  if (!a) return undefined
  return resolveFileUrl(a)
})

const menuAfterHours = [
  { path: '/admin/forum', title: '论坛', icon: ChatDotRound },
  { path: '/admin/notifications', title: '通知', icon: Bell },
  { path: '/admin/profile', title: '个人资料', icon: User },
  { path: '/admin/users', title: '用户', icon: UserFilled },
  { path: '/admin/project-categories', title: '项目分类', icon: CollectionTag },
  { path: '/admin/level-settings', title: '等级 / 设置', icon: Setting },
  { path: '/admin/system-settings', title: '系统设置', icon: SetUp },
]
</script>

<template>
  <el-container class="admin-root min-h-screen">
    <el-aside width="240px" class="admin-aside admin-aside-fixed flex flex-col">
      <div class="brand px-4 py-5 flex items-center gap-2 border-b border-white/10">
        <div class="h-9 w-9 rounded-lg bg-[#3b82f6] flex items-center justify-center text-white font-bold text-sm">
          WH
        </div>
        <div>
          <div class="text-white font-semibold text-sm tracking-wide">工时管理</div>
          <div class="text-xs text-slate-400">Admin Console</div>
        </div>
      </div>
      <el-scrollbar class="admin-aside-scroll flex-1 min-h-0">
        <el-menu
          :default-active="active"
          class="admin-menu border-0"
          background-color="transparent"
          text-color="#94a3b8"
          active-text-color="#f8fafc"
          router
          @select="onSidebarMenuSelect"
        >
          <el-menu-item v-for="item in menuBeforeHours" :key="item.path" :index="item.path">
            <el-icon class="mr-1"><component :is="item.icon" /></el-icon>
            <span>{{ item.title }}</span>
          </el-menu-item>
          <el-sub-menu index="sub-work-hours">
            <template #title>
              <el-icon class="mr-1"><Clock /></el-icon>
              <span>工时</span>
            </template>
            <el-menu-item index="/admin/work-hours/records">工时记录</el-menu-item>
            <el-menu-item index="/admin/work-hours/adjustments">工时协商中心</el-menu-item>
          </el-sub-menu>
          <el-sub-menu index="sub-announcements">
            <template #title>
              <el-icon class="mr-1"><Document /></el-icon>
              <span>公告</span>
            </template>
            <el-menu-item index="/admin/announcements/publish">新增公告</el-menu-item>
            <el-menu-item index="/admin/announcements/list">公告列表</el-menu-item>
          </el-sub-menu>
          <el-menu-item v-for="item in menuAfterHours" :key="item.path" :index="item.path">
            <el-icon class="mr-1"><component :is="item.icon" /></el-icon>
            <span>{{ item.title }}</span>
          </el-menu-item>
        </el-menu>
      </el-scrollbar>
    </el-aside>

    <el-container class="admin-right-col flex-col min-h-screen">
      <el-header class="admin-header admin-header-fixed flex items-center justify-between px-6">
        <div class="text-[#0f172a] font-semibold text-lg">
          {{ pageTitle }}
        </div>
        <div class="flex items-center gap-4">
          <el-badge :value="notificationStore.unreadCount" :hidden="notificationStore.unreadCount === 0" class="cursor-pointer">
            <el-button circle class="!border-slate-200" @click="onBellClick">
              <el-icon><Bell /></el-icon>
            </el-button>
          </el-badge>
          <el-dropdown trigger="click">
            <span class="el-dropdown-link flex items-center gap-2 cursor-pointer text-[#1e293b]">
              <el-avatar
                :key="`${auth.user?.id ?? ''}-${auth.user?.avatar || ''}`"
                :size="32"
                :src="headerAvatarSrc"
                class="!bg-[#3b82f6]"
              >{{
                auth.user?.displayName?.[0] || auth.user?.username?.[0] || 'A'
              }}</el-avatar>
              <span class="text-sm font-medium">{{ auth.user?.displayName || auth.user?.username }}</span>
            </span>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item @click="go('/admin/profile')">个人资料</el-dropdown-item>
                <el-dropdown-item @click="go('/admin/level-settings')">设置</el-dropdown-item>
                <el-dropdown-item divided @click="logout">退出登录</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </el-header>
      <el-main class="admin-main-scroll">
        <router-view v-slot="{ Component }">
          <transition name="fade" mode="out-in">
            <component :is="Component" />
          </transition>
        </router-view>
      </el-main>
    </el-container>
  </el-container>
</template>

<style scoped lang="scss">
.admin-root {
  background: var(--wh-brand-bg);
}
.admin-aside {
  background: linear-gradient(180deg, #0f172a 0%, #1e293b 100%);
  box-shadow: 4px 0 24px rgb(15 23 42 / 0.12);
}
.admin-aside-fixed {
  position: fixed;
  left: 0;
  top: 0;
  bottom: 0;
  z-index: 100;
  height: 100vh;
  overflow: hidden;
}
.admin-right-col {
  margin-left: 240px;
}
.admin-header-fixed {
  position: fixed;
  top: 0;
  left: 240px;
  right: 0;
  z-index: 90;
  width: auto !important;
}
.admin-menu {
  padding: 12px 8px;
}
.admin-menu :deep(.el-menu-item) {
  border-radius: 8px;
  margin-bottom: 4px;
}
.admin-menu :deep(.el-menu-item.is-active) {
  background: rgb(59 130 246 / 0.2) !important;
  color: #f8fafc !important;
}
.admin-menu :deep(.el-sub-menu__title) {
  border-radius: 8px;
  margin-bottom: 4px;
}
.admin-menu :deep(.el-menu--inline) {
  background: transparent !important;
}
.admin-menu :deep(.el-sub-menu .el-menu-item) {
  padding-left: 48px !important;
}
.admin-header {
  height: 64px !important;
  background: #fff;
  box-shadow: var(--wh-card-shadow);
  border-bottom: 1px solid rgb(226 232 240 / 0.9);
}
.admin-main-scroll {
  margin-top: 64px;
  padding: 24px;
  height: calc(100vh - 64px);
  overflow-y: auto;
  box-sizing: border-box;
}
.fade-enter-active,
.fade-leave-active {
  transition: opacity 0.15s ease;
}
.fade-enter-from,
.fade-leave-to {
  opacity: 0;
}
</style>
