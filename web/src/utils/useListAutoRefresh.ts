import { onMounted, onUnmounted } from 'vue'

/**
 * 列表/看板页：定时拉取最新数据 + 浏览器页签恢复前台时立即拉取。
 * 适用于「其它端改了数据、封禁到期、新注册」等需自动对齐的场景。
 *
 * 注意：各页面仍保留首次 onMounted(load)；本工具不重复触发首次加载。
 */
export function useListAutoRefresh(load: () => void | Promise<void>, intervalMs = 25000) {
  let timer: ReturnType<typeof setInterval> | null = null

  async function tick() {
    if (typeof document !== 'undefined' && document.visibilityState !== 'visible') return
    try {
      await load()
    } catch {
      /* 错误由 load 内处理 */
    }
  }

  function onVisibility() {
    if (document.visibilityState === 'visible') void tick()
  }

  onMounted(() => {
    timer = setInterval(() => void tick(), intervalMs)
    document.addEventListener('visibilitychange', onVisibility)
  })

  onUnmounted(() => {
    if (timer != null) {
      clearInterval(timer)
      timer = null
    }
    document.removeEventListener('visibilitychange', onVisibility)
  })
}
