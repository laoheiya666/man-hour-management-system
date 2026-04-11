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
      /* 与通知中心 Tab 角标同源（按任务/论坛/其它分类后的合计），避免与 /unread-count 不一致时铃铛不显示 */
      const byTab = await notificationsApi.getUnreadCountsByTab()
      unreadCount.value =
        (byTab.task ?? 0) + (byTab.forum ?? 0) + (byTab.other ?? 0)
    } catch {
      try {
        unreadCount.value = await notificationsApi.getUnreadCount()
      } catch {
        /* 保持原值 */
      }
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
