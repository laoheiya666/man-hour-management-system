<script setup lang="ts">
import { computed, onMounted, onBeforeUnmount } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import PreviewAvatar from '@/components/common/PreviewAvatar.vue'
import {
  Odometer,
  List,
  Clock,
  Bell,
  ChatDotRound,
  User,
  Operation,
} from '@element-plus/icons-vue'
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
  await router.push('/employee/notifications')
}

function logout() {
  auth.clearSession()
  router.replace('/login')
}

const menuItems = [
  { path: '/employee/dashboard', title: '工作台', icon: Odometer },
  { path: '/employee/my-tasks', title: '我的任务', icon: List },
  { path: '/employee/work-hour-records', title: '工时记录', icon: Clock },
  { path: '/employee/work-hour-negotiation', title: '工时协商中心', icon: Operation },
  { path: '/employee/announcements', title: '公告', icon: Bell },
  { path: '/employee/forum', title: '论坛', icon: ChatDotRound },
  { path: '/employee/notifications', title: '通知', icon: Bell },
  { path: '/employee/profile', title: '个人资料', icon: User },
]
</script>

<template>
  <el-container class="emp-root min-h-screen">
    <el-aside width="220px" class="emp-aside emp-aside-fixed flex flex-col">
      <div class="brand px-4 py-5 flex items-center gap-2 border-b border-white/10">
        <div class="h-9 w-9 rounded-lg bg-[#10b981] flex items-center justify-center text-white font-bold text-sm">
          WH
        </div>
        <div>
          <div class="text-white font-semibold text-sm">员工门户</div>
          <div class="text-xs text-slate-400">Work Hours</div>
        </div>
      </div>
      <el-scrollbar class="emp-aside-scroll flex-1 min-h-0">
        <el-menu
          :default-active="active"
          class="emp-menu border-0"
          background-color="transparent"
          text-color="#94a3b8"
          active-text-color="#f8fafc"
          router
          @select="onSidebarMenuSelect"
        >
          <el-menu-item v-for="item in menuItems" :key="item.path" :index="item.path">
            <el-icon class="mr-1"><component :is="item.icon" /></el-icon>
            <span>{{ item.title }}</span>
          </el-menu-item>
        </el-menu>
      </el-scrollbar>
    </el-aside>

    <el-container class="emp-right-col flex-col min-h-screen">
      <el-header class="emp-header emp-header-fixed flex items-center justify-between px-6">
        <div class="text-[#0f172a] font-semibold text-lg">
          {{ (route.meta.title as string) || '员工工作台' }}
        </div>
        <div class="flex items-center gap-4">
          <el-badge :value="notificationStore.unreadCount" :hidden="notificationStore.unreadCount === 0" class="cursor-pointer">
            <el-button circle class="!border-slate-200" @click="onBellClick">
              <el-icon><Bell /></el-icon>
            </el-button>
          </el-badge>
          <el-dropdown trigger="click">
            <span class="el-dropdown-link flex items-center gap-2 cursor-pointer text-[#1e293b]">
              <PreviewAvatar
                :key="`${auth.user?.id ?? ''}-${auth.user?.avatar || ''}`"
                :size="32"
                :src="auth.user?.avatar"
                :fallback-text="auth.user?.displayName || auth.user?.username || 'U'"
              />
              <span class="text-sm font-medium">{{ auth.user?.displayName || auth.user?.username }}</span>
            </span>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item @click="go('/employee/profile')">个人资料</el-dropdown-item>
                <el-dropdown-item divided @click="logout">退出登录</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </el-header>
      <el-main class="emp-main-scroll">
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
.emp-root {
  background: var(--wh-brand-bg);
}
.emp-aside {
  background: linear-gradient(180deg, #0f172a 0%, #1e293b 100%);
  box-shadow: 4px 0 24px rgb(15 23 42 / 0.12);
}
.emp-aside-fixed {
  position: fixed;
  left: 0;
  top: 0;
  bottom: 0;
  z-index: 100;
  height: 100vh;
  overflow: hidden;
}
.emp-right-col {
  margin-left: 220px;
}
.emp-header-fixed {
  position: fixed;
  top: 0;
  left: 220px;
  right: 0;
  z-index: 90;
  width: auto !important;
}
.emp-menu {
  padding: 12px 8px;
}
.emp-menu :deep(.el-menu-item) {
  border-radius: 8px;
  margin-bottom: 4px;
}
.emp-menu :deep(.el-menu-item.is-active) {
  background: rgb(16 185 129 / 0.2) !important;
  color: #f8fafc !important;
}
.emp-header {
  height: 64px !important;
  background: #fff;
  box-shadow: var(--wh-card-shadow);
  border-bottom: 1px solid rgb(226 232 240 / 0.9);
}
.emp-main-scroll {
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
