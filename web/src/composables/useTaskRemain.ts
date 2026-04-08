import { onMounted, onUnmounted, ref, watch, type Ref } from 'vue'
import { remainTask } from '@/api/tasks'

function parseDeadlineMs(s: string | null | undefined): number | null {
  if (s == null || !String(s).trim()) return null
  const t = String(s).trim()
  const normalized = t.includes('T') ? t : t.replace(' ', 'T')
  const ms = Date.parse(normalized)
  return Number.isNaN(ms) ? null : ms
}

/**
 * 根据任务详情里的 submitDeadline 每秒本地倒计时；必要时与接口结果对照。
 * （进行中 / 已打回等阶段由 enabled 控制）
 */
export function useTaskRemain(
  taskId: Ref<number | undefined>,
  enabled: Ref<boolean>,
  submitDeadline: Ref<string | null | undefined>
) {
  const secondsToDeadline = ref<number | null>(null)
  const warn15Min = ref(false)
  let warned = false
  let tickTimer: ReturnType<typeof setInterval> | null = null
  let syncTimer: ReturnType<typeof setInterval> | null = null

  function beepOnce() {
    try {
      const ctx = new AudioContext()
      const o = ctx.createOscillator()
      const g = ctx.createGain()
      o.connect(g)
      g.connect(ctx.destination)
      o.frequency.value = 880
      g.gain.value = 0.08
      o.start()
      setTimeout(() => {
        o.stop()
        ctx.close()
      }, 120)
    } catch {
      /* ignore */
    }
  }

  function tickLocal() {
    if (!enabled.value) {
      secondsToDeadline.value = null
      warn15Min.value = false
      return
    }
    const ms = parseDeadlineMs(submitDeadline.value)
    if (ms == null) {
      secondsToDeadline.value = null
      warn15Min.value = false
      return
    }
    const sec = Math.max(0, Math.floor((ms - Date.now()) / 1000))
    secondsToDeadline.value = sec
    const w = sec > 0 && sec <= 900
    warn15Min.value = w
    if (w && !warned) {
      warned = true
      beepOnce()
    }
  }

  async function syncFromApi() {
    if (!enabled.value || taskId.value == null) return
    try {
      const r = await remainTask(taskId.value)
      if (r.warn15Min === true && !warned && enabled.value) {
        warned = true
        beepOnce()
      }
    } catch {
      /* 本地 tick 仍能显示 */
    }
  }

  watch(submitDeadline, () => {
    warned = false
    tickLocal()
  })

  watch(
    enabled,
    (en) => {
      if (!en) {
        secondsToDeadline.value = null
        warn15Min.value = false
        return
      }
      warned = false
      tickLocal()
    },
    { immediate: true }
  )

  onMounted(() => {
    tickTimer = setInterval(tickLocal, 1000)
    void syncFromApi()
    syncTimer = setInterval(() => void syncFromApi(), 60_000)
  })

  onUnmounted(() => {
    if (tickTimer) clearInterval(tickTimer)
    if (syncTimer) clearInterval(syncTimer)
  })

  return { secondsToDeadline, warn15Min }
}
