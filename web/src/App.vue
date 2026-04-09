<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { useNotificationSocket } from '@/composables/useNotificationSocket'
import { useNotificationStore } from '@/stores/notification'
import { useUiPreferencesStore } from '@/stores/uiPreferences'
import { getToken } from '@/utils/token'
import { playNotificationBeep, primeNotificationSoundUnlock } from '@/utils/notificationSound'

const notificationStore = useNotificationStore()
const uiPrefs = useUiPreferencesStore()

const notificationSoundArmed = ref(false)
let lastUnreadForSound = 0

primeNotificationSoundUnlock()
useNotificationSocket()

watch(
  () => notificationStore.unreadCount,
  (n) => {
    if (!notificationSoundArmed.value) {
      lastUnreadForSound = n
      return
    }
    if (n > lastUnreadForSound && uiPrefs.notificationSoundEnabled) {
      void playNotificationBeep()
    }
    lastUnreadForSound = n
  }
)

onMounted(async () => {
  uiPrefs.loadFromStorage()
  if (getToken()) {
    await notificationStore.refreshUnreadCount()
  }
  lastUnreadForSound = notificationStore.unreadCount
  notificationSoundArmed.value = true
})
</script>

<template>
  <router-view />
</template>
