import { onUnmounted, watch } from 'vue'
import { storeToRefs } from 'pinia'
import { useAuthStore } from '@/stores/auth'
import { useNotificationStore } from '@/stores/notification'
import { useUiPreferencesStore } from '@/stores/uiPreferences'
import { getToken } from '@/utils/token'
function playBeep() {
  try {
    const Ctx = window.AudioContext || (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext
    if (!Ctx) return
    const ctx = new Ctx()
    const osc = ctx.createOscillator()
    const gain = ctx.createGain()
    osc.connect(gain)
    gain.connect(ctx.destination)
    osc.frequency.value = 880
    osc.type = 'sine'
    gain.gain.setValueAtTime(0.08, ctx.currentTime)
    gain.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + 0.12)
    osc.start(ctx.currentTime)
    osc.stop(ctx.currentTime + 0.12)
  } catch {
    /* ignore */
  }
}

export function useNotificationSocket() {
  const auth = useAuthStore()
  const { token } = storeToRefs(auth)
  const notificationStore = useNotificationStore()
  let socket: WebSocket | null = null
  let reconnectTimer: ReturnType<typeof setTimeout> | null = null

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

    const base = import.meta.env.VITE_WS_BASE.replace(/\/$/, '')
    const url = `${base}/ws/notifications?token=${encodeURIComponent(jwt)}`

    try {
      socket = new WebSocket(url)
    } catch {
      return
    }

    socket.onmessage = async () => {
      const prev = notificationStore.unreadCount
      try {
        await notificationStore.refreshUnreadCount()
      } catch {
        notificationStore.bumpUnread()
      }
      notificationStore.bumpNotificationListRefresh()
      const next = notificationStore.unreadCount
      const soundOn = useUiPreferencesStore().notificationSoundEnabled
      if (next > prev && soundOn) {
        playBeep()
      }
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
