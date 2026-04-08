import { onMounted, onBeforeUnmount, type Ref, watch } from 'vue'

/**
 * 任务详情页轮询：页面可见且 enabled 为 true 时每隔 intervalMs 调用 fn。
 */
export function useTaskDetailPoll(fn: () => void | Promise<void>, enabled: Ref<boolean>, intervalMs = 4500) {
  let timer: ReturnType<typeof setInterval> | null = null

  const tick = () => {
    if (typeof document !== 'undefined' && document.visibilityState !== 'visible') {
      return
    }
    if (!enabled.value) {
      return
    }
    void fn()
  }

  const arm = () => {
    if (timer != null) {
      clearInterval(timer)
      timer = null
    }
    if (!enabled.value) {
      return
    }
    timer = setInterval(tick, intervalMs)
  }

  watch(enabled, arm, { immediate: true })

  onMounted(() => {
    document.addEventListener('visibilitychange', tick)
    arm()
  })

  onBeforeUnmount(() => {
    document.removeEventListener('visibilitychange', tick)
    if (timer != null) {
      clearInterval(timer)
    }
  })
}
