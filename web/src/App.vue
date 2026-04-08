<script setup lang="ts">
import { onMounted } from 'vue'
import { useNotificationSocket } from '@/composables/useNotificationSocket'
import { useNotificationStore } from '@/stores/notification'
import { useUiPreferencesStore } from '@/stores/uiPreferences'
import { getToken } from '@/utils/token'

const notificationStore = useNotificationStore()
const uiPrefs = useUiPreferencesStore()

useNotificationSocket()

onMounted(() => {
  uiPrefs.loadFromStorage()
  if (getToken()) {
    notificationStore.refreshUnreadCount()
  }
})
</script>

<template>
  <router-view />
</template>
