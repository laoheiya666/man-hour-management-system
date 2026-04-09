import { onUnmounted, watch } from 'vue'
import { storeToRefs } from 'pinia'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useNotificationStore } from '@/stores/notification'
import { useUiPreferencesStore } from '@/stores/uiPreferences'
import { getToken } from '@/utils/token'
import { getWsBase } from '@/utils/apiBase'
import { playNotificationBeep } from '@/utils/notificationSound'
import * as annApi from '@/api/announcements'

export function useNotificationSocket() {
  const auth = useAuthStore()
  const { token } = storeToRefs(auth)
  const router = useRouter()
  const notificationStore = useNotificationStore()
  let socket: WebSocket | null = null
  let reconnectTimer: ReturnType<typeof setTimeout> | null = null

  async function handleMandatoryPush() {
    if (!getToken()) return
    if (auth.user?.role === 'ADMIN') return
    try {
      const check = await annApi.mandatoryCheck()
      if (check?.mustRead !== true) return
      const cur = router.currentRoute.value
      if (cur.name === 'mandatory-announcements') {
        window.dispatchEvent(new CustomEvent('wh-mandatory-refresh'))
        return
      }
      await router.push({
        name: 'mandatory-announcements',
        query: { redirect: cur.fullPath },
      })
    } catch {
      /* 网络失败时不打断使用 */
    }
  }

  function disconnect() {
    if (reconnectTimer) {
      clearTimeout(reconnectTimer)
      reconnectTimer = null
    }
    if (socket) {
      socket.onopen = null
      socket.onmessage = null
      socket.onerror = null
      socket.onclose = null
      try {
        socket.close()
      } catch {
        /* ignore */
      }
      socket = null
    }
  }

  function connect() {
    disconnect()
    const jwt = getToken()
    if (!jwt) return

    const base = getWsBase()
    const url = `${base}/ws/notifications?token=${encodeURIComponent(jwt)}`

    try {
      socket = new WebSocket(url)
    } catch {
      return
    }

    socket.onmessage = async (ev: MessageEvent) => {
      let msgType = 'notification'
      try {
        const data = JSON.parse(String(ev.data)) as { type?: string }
        if (data && typeof data.type === 'string') {
          msgType = data.type
        }
      } catch {
        /* 兼容非 JSON */
      }

      const soundOn = useUiPreferencesStore().notificationSoundEnabled

      if (msgType === 'mandatory_announcement') {
        await handleMandatoryPush()
        if (soundOn) void playNotificationBeep()
        return
      }

      if (msgType === 'my_tasks') {
        window.dispatchEvent(new CustomEvent('wh-my-tasks-refresh'))
        if (soundOn) void playNotificationBeep()
        return
      }

      try {
        await notificationStore.refreshUnreadCount()
      } catch {
        notificationStore.bumpUnread()
      }
      notificationStore.bumpNotificationListRefresh()
      /* 普通通知：提示音由 App.vue 监听未读数变化统一播放（含管理端轮询等） */
    }

    socket.onclose = () => {
      if (getToken()) {
        reconnectTimer = setTimeout(connect, 5000)
      }
    }
  }

  watch(
    token,
    (t) => {
      if (t) connect()
      else disconnect()
    },
    { immediate: true }
  )

  onUnmounted(() => disconnect())

  return {
    connect,
    disconnect,
  }
}
