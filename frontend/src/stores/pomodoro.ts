import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { pomodoroApi } from '@/entities/pomodoro/api'
import type { PomodoroMode, PomodoroSession, PomodoroSettings } from '@/entities/pomodoro/types'
import type { ID } from '@/shared/types'

export type PomodoroPhase = 'idle' | 'focusing' | 'paused' | 'break'

/** 自动流转事件（供 UI 播提示音/Toast），仅在 store 层自动完成时发出 */
export type PomodoroAutoEvent = 'focus-complete' | 'break-end'

const SETTINGS_KEY = 'workbench.pomodoro.settings'

const DEFAULT_SETTINGS: PomodoroSettings = {
  focusMinutes: 25,
  breakMinutes: 5,
  autoStartBreak: true,
}

function readInitialSettings(): PomodoroSettings {
  try {
    const raw = localStorage.getItem(SETTINGS_KEY)
    if (!raw) return { ...DEFAULT_SETTINGS }
    const parsed = JSON.parse(raw) as Partial<PomodoroSettings> | null
    if (!parsed || typeof parsed !== 'object') return { ...DEFAULT_SETTINGS }
    const focusMinutes = Number(parsed.focusMinutes)
    const breakMinutes = Number(parsed.breakMinutes)
    return {
      focusMinutes:
        Number.isFinite(focusMinutes) && focusMinutes >= 0 ? focusMinutes : DEFAULT_SETTINGS.focusMinutes,
      breakMinutes:
        Number.isFinite(breakMinutes) && breakMinutes >= 0 ? breakMinutes : DEFAULT_SETTINGS.breakMinutes,
      autoStartBreak:
        typeof parsed.autoStartBreak === 'boolean' ? parsed.autoStartBreak : DEFAULT_SETTINGS.autoStartBreak,
    }
  } catch {
    return { ...DEFAULT_SETTINGS }
  }
}

// 模块顶层幂等标志：restoreFromServer 全页只成功执行一次（失败时重置允许重试）
let restoreLoaded = false

export const usePomodoroStore = defineStore('pomodoro', () => {
  const phase = ref<PomodoroPhase>('idle')
  const session = ref<PomodoroSession | null>(null)
  const linkedTaskId = ref<ID | null>(null)
  const settings = ref<PomodoroSettings>(readInitialSettings())

  // 响应式时钟：tick / 恢复可见时更新；elapsed/remaining 全部由它与参照点求差得出，不累加计数
  const now = ref<number>(Date.now())
  // 参照点：elapsedBase 为参照时刻的已计秒数，referenceAt 为参照时刻的本地毫秒时间戳（null=已冻结）
  const elapsedBase = ref(0)
  const referenceAt = ref<number | null>(null)
  const breakEndsAt = ref<number | null>(null)

  let timer: number | null = null

  // 自动流转事件流：每次发出都是新对象，UI watch 它做提示音/Toast
  const lastAutoEvent = ref<{ kind: PomodoroAutoEvent; seq: number } | null>(null)
  let autoEventSeq = 0
  function emitAutoEvent(kind: PomodoroAutoEvent): void {
    lastAutoEvent.value = { kind, seq: ++autoEventSeq }
  }

  // 自动完成失败标志：倒计时到 0 自动 complete 失败（如断网）后置位，
  // 停止 tick 每秒自动重试（避免请求 + 错误 toast 风暴）；
  // 用户手动操作（开始/暂停/恢复/完成/放弃）成功后清除
  const autoCompleteFailed = ref(false)

  function onTick(): void {
    now.value = Date.now()
    if (phase.value === 'break') {
      if (breakEndsAt.value !== null && now.value >= breakEndsAt.value) {
        toIdle()
        emitAutoEvent('break-end')
      }
      return
    }
    // 倒计时专注走到 0：store 层自动完成（页面卸载/后台节流时依然生效）；
    // 失败时置 autoCompleteFailed，不再每秒重试，等待用户手动操作
    if (
      phase.value === 'focusing' &&
      remainingSeconds.value === 0 &&
      !autoCompleteFailed.value
    ) {
      void complete()
        .then(() => emitAutoEvent('focus-complete'))
        .catch(() => {
          autoCompleteFailed.value = true
        })
    }
  }

  // interval 仅在非 idle 时存活，idle 时清理防泄漏
  function syncTimer(): void {
    if (phase.value === 'idle') {
      if (timer !== null) {
        window.clearInterval(timer)
        timer = null
      }
    } else if (timer === null) {
      timer = window.setInterval(onTick, 1000)
    }
  }

  // 抗后台节流：重新可见时强制重算（监听器生命周期=页面生命周期，可接受）
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'visible') {
      onTick()
    }
  })

  const elapsedSeconds = computed<number>(() => {
    if (phase.value === 'focusing' && referenceAt.value !== null) {
      return Math.max(0, Math.floor(elapsedBase.value + (now.value - referenceAt.value) / 1000))
    }
    return Math.max(0, Math.floor(elapsedBase.value))
  })

  const remainingSeconds = computed<number | null>(() => {
    // 自动完成失败待手动处理时，remaining 稳定按 0 展示（计时环满/空稳定，不再变化）
    if (autoCompleteFailed.value) return 0
    if (phase.value === 'break' && breakEndsAt.value !== null) {
      return Math.max(0, Math.ceil((breakEndsAt.value - now.value) / 1000))
    }
    const current = session.value
    if (current && current.mode === 2 && current.plannedSeconds != null) {
      return Math.max(0, current.plannedSeconds - elapsedSeconds.value)
    }
    return null
  })

  function updateSettings(patch: Partial<PomodoroSettings>): void {
    settings.value = { ...settings.value, ...patch }
    localStorage.setItem(SETTINGS_KEY, JSON.stringify(settings.value))
  }

  function toIdle(): void {
    phase.value = 'idle'
    session.value = null
    breakEndsAt.value = null
    elapsedBase.value = 0
    referenceAt.value = null
    now.value = Date.now()
    syncTimer()
  }

  // 休息为纯前端阶段：breakEndsAt 倒计时到 0 自动回 idle
  function startBreak(): void {
    breakEndsAt.value = Date.now() + settings.value.breakMinutes * 60 * 1000
    session.value = null
    phase.value = 'break'
    syncTimer()
  }

  async function startFocus(options?: { taskId?: ID | null; mode?: PomodoroMode }): Promise<void> {
    // mode 显式传入时用传入值，否则维持按 settings 派生（focusMinutes>0 → 倒计时）
    const mode: PomodoroMode = options?.mode ?? (settings.value.focusMinutes > 0 ? 2 : 1)
    const countdown = mode === 2
    const created = await pomodoroApi.start({
      taskId: options?.taskId ?? null,
      mode,
      plannedSeconds: countdown ? settings.value.focusMinutes * 60 : null,
    })
    session.value = created
    linkedTaskId.value = created.taskId ?? options?.taskId ?? null
    phase.value = 'focusing'
    elapsedBase.value = 0
    referenceAt.value = Date.now()
    now.value = referenceAt.value
    breakEndsAt.value = null
    autoCompleteFailed.value = false
    syncTimer()
  }

  async function pause(): Promise<void> {
    const current = session.value
    if (!current || phase.value !== 'focusing') return
    const updated = await pomodoroApi.pause(current.id)
    autoCompleteFailed.value = false
    session.value = updated
    elapsedBase.value = elapsedSeconds.value
    referenceAt.value = null
    phase.value = updated.pausedAt ? 'paused' : 'focusing'
    syncTimer()
  }

  async function resume(): Promise<void> {
    const current = session.value
    if (!current || phase.value !== 'paused') return
    const updated = await pomodoroApi.resume(current.id)
    autoCompleteFailed.value = false
    session.value = updated
    referenceAt.value = Date.now()
    now.value = referenceAt.value
    phase.value = updated.pausedAt ? 'paused' : 'focusing'
    syncTimer()
  }

  // 防重入：自动完成（每秒 tick）与手动完成并发时只放行一次
  let completing = false

  async function complete(): Promise<void> {
    const current = session.value
    if (completing || !current || (phase.value !== 'focusing' && phase.value !== 'paused')) return
    completing = true
    try {
      const frozen = elapsedSeconds.value
      await pomodoroApi.finish(current.id, 2)
      autoCompleteFailed.value = false
      elapsedBase.value = frozen
      referenceAt.value = null
      if (current.mode === 2 && settings.value.autoStartBreak && settings.value.breakMinutes > 0) {
        startBreak()
      } else {
        toIdle()
      }
    } finally {
      completing = false
    }
  }

  async function discard(): Promise<void> {
    const current = session.value
    if (!current) return
    await pomodoroApi.finish(current.id, 3)
    autoCompleteFailed.value = false
    toIdle()
  }

  function skipBreak(): void {
    if (phase.value !== 'break') return
    toIdle()
  }

  function endBreakEarly(): void {
    skipBreak()
  }

  async function restoreFromServer(): Promise<void> {
    if (restoreLoaded) return
    if (phase.value !== 'idle') return
    restoreLoaded = true
    try {
      const snapshot = await pomodoroApi.getActive()
      if (!snapshot) return
      const restored = snapshot.session
      session.value = restored
      linkedTaskId.value = restored.taskId
      const startedMs = Date.parse(restored.startedAt)
      if (restored.pausedAt) {
        const pausedMs = Date.parse(restored.pausedAt)
        const fromTimestamps =
          Number.isFinite(startedMs) && Number.isFinite(pausedMs) ? (pausedMs - startedMs) / 1000 : 0
        elapsedBase.value = Math.max(0, restored.elapsedSeconds || fromTimestamps)
        referenceAt.value = null
        phase.value = 'paused'
      } else {
        const serverNowMs = snapshot.serverNowMs
        const fromTimestamps =
          Number.isFinite(startedMs) && Number.isFinite(serverNowMs)
            ? (serverNowMs - startedMs) / 1000
            : 0
        elapsedBase.value = Math.max(0, restored.elapsedSeconds || fromTimestamps)
        referenceAt.value = Date.now()
        now.value = referenceAt.value
        phase.value = 'focusing'
      }
      syncTimer()
    } catch {
      // 恢复失败（未登录 / 网络异常）时重置标志，允许下次调用重试
      restoreLoaded = false
    }
  }

  return {
    phase,
    session,
    linkedTaskId,
    settings,
    elapsedSeconds,
    remainingSeconds,
    lastAutoEvent,
    updateSettings,
    startFocus,
    pause,
    resume,
    complete,
    discard,
    skipBreak,
    endBreakEarly,
    restoreFromServer,
  }
})
