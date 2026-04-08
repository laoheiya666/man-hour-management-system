import { defineStore } from 'pinia'
import { ref } from 'vue'
import * as notificationsApi from '@/api/notifications'

export const useNotificationStore = defineStore('notification', () => {
  const unreadCount = ref(0)
  const loading = ref(false)
  /** 递增后通知列表页应重新拉取（WebSocket、点击铃铛） */
  const listRefreshTick = ref(0)

  async function refreshUnreadCount() {
    loading.value = true
    try {
      unreadCount.value = await notificationsApi.getUnreadCount()
    } catch {
      unreadCount.value = unreadCount.value
    } finally {
      loading.value = false
    }
  }

  function bumpUnread() {
    unreadCount.value += 1
  }

  function bumpNotificationListRefresh() {
    listRefreshTick.value += 1
  }

  return {
    unreadCount,
    loading,
    listRefreshTick,
    refreshUnreadCount,
    bumpUnread,
    bumpNotificationListRefresh,
  }
})
