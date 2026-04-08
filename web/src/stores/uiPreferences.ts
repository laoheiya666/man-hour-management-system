import { defineStore } from 'pinia'
import { ref } from 'vue'

const NOTIFICATION_SOUND_KEY = 'wh_notification_sound_enabled'

/** 仅前端本地化偏好（如通知提示音），默认与「设置」页开关一致 */
export const useUiPreferencesStore = defineStore('uiPreferences', () => {
  const notificationSoundEnabled = ref(true)

  function loadFromStorage() {
    try {
      const v = localStorage.getItem(NOTIFICATION_SOUND_KEY)
      if (v === null) {
        notificationSoundEnabled.value = true
        return
      }
      notificationSoundEnabled.value = v !== 'false' && v !== '0'
    } catch {
      notificationSoundEnabled.value = true
    }
  }

  function setNotificationSoundEnabled(on: boolean) {
    notificationSoundEnabled.value = on
    try {
      localStorage.setItem(NOTIFICATION_SOUND_KEY, on ? '1' : '0')
    } catch {
      /* ignore */
    }
  }

  return {
    notificationSoundEnabled,
    loadFromStorage,
    setNotificationSoundEnabled,
  }
})
