import { defineStore } from 'pinia'
import { ref } from 'vue'

const NOTIFICATION_SOUND_KEY = 'wh_notification_sound_enabled'
const WORKHOUR_EXPORT_SIMPLE_BTN_KEY = 'wh_workhour_export_simple_btn'
const WORKHOUR_EXPORT_FULL_BTN_KEY = 'wh_workhour_export_full_btn'

/** 仅前端本地化偏好（如通知提示音），默认与「设置」页开关一致 */
export const useUiPreferencesStore = defineStore('uiPreferences', () => {
  const notificationSoundEnabled = ref(true)
  /** 「我的工时记录」页是否显示简版导出按钮 */
  const workHourExportSimpleButtonEnabled = ref(true)
  /** 「我的工时记录」页是否显示完整版导出按钮 */
  const workHourExportFullButtonEnabled = ref(true)

  function loadFromStorage() {
    try {
      const v = localStorage.getItem(NOTIFICATION_SOUND_KEY)
      if (v === null) {
        notificationSoundEnabled.value = true
      } else {
        notificationSoundEnabled.value = v !== 'false' && v !== '0'
      }
    } catch {
      notificationSoundEnabled.value = true
    }
    try {
      const s = localStorage.getItem(WORKHOUR_EXPORT_SIMPLE_BTN_KEY)
      workHourExportSimpleButtonEnabled.value = s === null ? true : s !== '0' && s !== 'false'
      const f = localStorage.getItem(WORKHOUR_EXPORT_FULL_BTN_KEY)
      workHourExportFullButtonEnabled.value = f === null ? true : f !== '0' && f !== 'false'
    } catch {
      workHourExportSimpleButtonEnabled.value = true
      workHourExportFullButtonEnabled.value = true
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

  function setWorkHourExportSimpleButtonEnabled(on: boolean) {
    workHourExportSimpleButtonEnabled.value = on
    try {
      localStorage.setItem(WORKHOUR_EXPORT_SIMPLE_BTN_KEY, on ? '1' : '0')
    } catch {
      /* ignore */
    }
  }

  function setWorkHourExportFullButtonEnabled(on: boolean) {
    workHourExportFullButtonEnabled.value = on
    try {
      localStorage.setItem(WORKHOUR_EXPORT_FULL_BTN_KEY, on ? '1' : '0')
    } catch {
      /* ignore */
    }
  }

  return {
    notificationSoundEnabled,
    workHourExportSimpleButtonEnabled,
    workHourExportFullButtonEnabled,
    loadFromStorage,
    setNotificationSoundEnabled,
    setWorkHourExportSimpleButtonEnabled,
    setWorkHourExportFullButtonEnabled,
  }
})
