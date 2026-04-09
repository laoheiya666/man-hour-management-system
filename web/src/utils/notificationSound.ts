/**
 * 通知提示音（多重兜底）：
 * 1) 共享 HTMLAudioElement + 内存 WAV（多数环境下比反复 new AudioContext 更稳）
 * 2) 共享 AudioContext 振荡器
 * 3) 临时 new Audio(同一 blob) 再 play
 *
 * 浏览器「自动播放策略」下，无法做到绝对零交互即发声；在登录、侧栏导航、铃铛等
 * 用户手势的同步路径调用 unlockNotificationSoundFromUserGesture，可把「有通知没声音」压到最低。
 */

let cachedBlobUrl: string | null = null
let sharedCtx: AudioContext | null = null
let sharedBeepAudio: HTMLAudioElement | null = null
let unlockAttached = false
/** 已成功用静音 play 解锁共享 Audio，后续可听播放更受策略信任 */
let htmlMutedPrimed = false

function getConstructor(): (typeof AudioContext) | null {
  if (typeof window === 'undefined') return null
  const w = window as Window & { webkitAudioContext?: typeof AudioContext }
  return window.AudioContext || w.webkitAudioContext || null
}

function getSharedAudioContext(): AudioContext | null {
  const Ctor = getConstructor()
  if (!Ctor) return null
  if (!sharedCtx || sharedCtx.state === 'closed') {
    sharedCtx = new Ctor()
  }
  return sharedCtx
}

/**
 * 四连击短音（节奏接近常见 IM 新消息「哒哒哒哒」，易察觉；音高为 F5/G5 交替，原创合成非第三方采样）。
 */
const QUAD_STEP_SEC = 0.082
const QUAD_ONSET = [0, QUAD_STEP_SEC, QUAD_STEP_SEC * 2, QUAD_STEP_SEC * 3] as const
const QUAD_FREQ = [698.46, 783.99, 698.46, 783.99] as const // F5 / G5 交替

function quadSyntheticSample(t: number): number {
  let sum = 0
  for (let k = 0; k < 4; k++) {
    const u = t - QUAD_ONSET[k]
    if (u < 0) continue
    const attack = 1 - Math.exp(-u * 190)
    const decay = Math.exp(-u * 34)
    sum += Math.sin(2 * Math.PI * QUAD_FREQ[k] * t) * attack * decay * 0.32
  }
  return sum
}

function buildBeepWavPcm16(): ArrayBuffer {
  const sampleRate = 24000
  const durationSec = QUAD_ONSET[3] + 0.11
  const numSamples = Math.floor(sampleRate * durationSec)
  const numChannels = 1
  const bitsPerSample = 16
  const blockAlign = (numChannels * bitsPerSample) / 8
  const byteRate = sampleRate * blockAlign
  const dataSize = numSamples * blockAlign
  const buffer = new ArrayBuffer(44 + dataSize)
  const v = new DataView(buffer)

  const wStr = (off: number, s: string) => {
    for (let i = 0; i < s.length; i++) v.setUint8(off + i, s.charCodeAt(i))
  }
  wStr(0, 'RIFF')
  v.setUint32(4, 36 + dataSize, true)
  wStr(8, 'WAVE')
  wStr(12, 'fmt ')
  v.setUint32(16, 16, true)
  v.setUint16(20, 1, true)
  v.setUint16(22, numChannels, true)
  v.setUint32(24, sampleRate, true)
  v.setUint32(28, byteRate, true)
  v.setUint16(32, blockAlign, true)
  v.setUint16(34, bitsPerSample, true)
  wStr(36, 'data')
  v.setUint32(40, dataSize, true)

  let offset = 44
  for (let i = 0; i < numSamples; i++) {
    const t = i / sampleRate
    const sample = quadSyntheticSample(t)
    const q = Math.max(-32768, Math.min(32767, Math.round(sample * 32767)))
    v.setInt16(offset, q, true)
    offset += 2
  }
  return buffer
}

function getBeepBlobUrl(): string {
  if (cachedBlobUrl) return cachedBlobUrl
  const buf = buildBeepWavPcm16()
  cachedBlobUrl = URL.createObjectURL(new Blob([buf], { type: 'audio/wav' }))
  return cachedBlobUrl
}

function getSharedBeepAudio(): HTMLAudioElement {
  if (!sharedBeepAudio) {
    sharedBeepAudio = new Audio(getBeepBlobUrl())
    sharedBeepAudio.preload = 'auto'
  }
  return sharedBeepAudio
}

function tryResumeContext(): void {
  const ctx = getSharedAudioContext()
  if (ctx?.state === 'suspended') void ctx.resume().catch(() => {})
}

/** 静音 play 一次，在同源策略下解锁共享 HTMLAudio（必须在用户手势栈内发起 play）。 */
function primeSharedHtmlAudioMutedOnce(): void {
  if (htmlMutedPrimed) return
  try {
    const el = getSharedBeepAudio()
    const wasMuted = el.muted
    const wasVol = el.volume
    el.muted = true
    el.volume = 0
    el.currentTime = 0
    void el
      .play()
      .then(() => {
        el.pause()
        el.currentTime = 0
        el.muted = wasMuted
        el.volume = wasVol > 0 ? wasVol : 0.42
        htmlMutedPrimed = true
      })
      .catch(() => {
        el.muted = wasMuted
        el.volume = wasVol > 0 ? wasVol : 0.42
      })
  } catch {
    /* ignore */
  }
}

function onGlobalGestureUnlock(): void {
  tryResumeContext()
  void primeSharedHtmlAudioMutedOnce()
}

/** 尽早挂监听：任意首次点击/按键即尝试 resume + 静音解锁 HTMLAudio */
export function primeNotificationSoundUnlock(): void {
  if (typeof document === 'undefined') return
  attachUnlockListenersOnce()
}

function attachUnlockListenersOnce(): void {
  if (unlockAttached || typeof document === 'undefined') return
  unlockAttached = true
  document.addEventListener('pointerdown', onGlobalGestureUnlock, { passive: true, capture: true })
  document.addEventListener('keydown', onGlobalGestureUnlock, { passive: true, capture: true })
  document.addEventListener(
    'visibilitychange',
    () => {
      if (document.visibilityState === 'visible') tryResumeContext()
    },
    { passive: true }
  )
}

/**
 * 在「确定由用户点击触发」的同步代码路径开头调用（登录、注册提交、侧栏 go、铃铛等）。
 * 勿放在 await 之后，否则手势消费完毕，解锁概率大幅下降。
 */
export function unlockNotificationSoundFromUserGesture(): void {
  if (typeof window === 'undefined') return
  attachUnlockListenersOnce()
  onGlobalGestureUnlock()
}

async function playWebAudioOscillator(): Promise<boolean> {
  try {
    const ctx = getSharedAudioContext()
    if (!ctx) return false
    if (ctx.state === 'suspended') {
      await ctx.resume().catch(() => {})
    }
    if (ctx.state !== 'running') return false

    const t0 = ctx.currentTime
    for (let k = 0; k < 4; k++) {
      const o = ctx.createOscillator()
      const g = ctx.createGain()
      o.type = 'sine'
      o.frequency.value = QUAD_FREQ[k]
      o.connect(g)
      g.connect(ctx.destination)
      const s = t0 + QUAD_ONSET[k]
      g.gain.setValueAtTime(0, s)
      g.gain.linearRampToValueAtTime(0.072, s + 0.004)
      g.gain.exponentialRampToValueAtTime(0.001, s + 0.076)
      o.start(s)
      o.stop(s + 0.084)
    }
    return true
  } catch {
    return false
  }
}

export async function playNotificationBeep(): Promise<void> {
  if (typeof window === 'undefined') return
  attachUnlockListenersOnce()
  tryResumeContext()
  const blobUrl = getBeepBlobUrl()

  try {
    const el = getSharedBeepAudio()
    el.muted = false
    if (el.volume < 0.05) el.volume = 0.42
    el.currentTime = 0
    await el.play()
    return
  } catch {
    /* 继续兜底 */
  }

  if (await playWebAudioOscillator()) return

  try {
    const a = new Audio(blobUrl)
    a.volume = 0.42
    await a.play()
  } catch {
    /* 三路均失败则放弃（仍受浏览器策略约束） */
  }
}
