<script setup lang="ts">
import { computed, ref } from 'vue'
import { Coffee, Pause, Play, SkipForward, Square, X } from 'lucide-vue-next'
import Button from '@/shared/ui/Button.vue'
import Dialog from '@/shared/ui/Dialog.vue'
import TaskPicker from './TaskPicker.vue'
import { usePomodoroStore } from '@/stores/pomodoro'
import { useToastStore } from '@/shared/ui/toast-store'
import type { PomodoroMode } from '@/entities/pomodoro/types'

const pomodoroStore = usePomodoroStore()
const toast = useToastStore()

const phase = computed(() => pomodoroStore.phase)

// ── idle 模式选择 ─────────────────────────────────────────
const countdownAvailable = computed(() => pomodoroStore.settings.focusMinutes > 0)
const selectedMode = ref<PomodoroMode>(pomodoroStore.settings.focusMinutes > 0 ? 2 : 1)

const modeOptions = computed(() => [
  { value: 1 as PomodoroMode, label: '正计时' },
  {
    value: 2 as PomodoroMode,
    label: countdownAvailable.value
      ? `倒计时 · ${pomodoroStore.settings.focusMinutes} 分钟`
      : '倒计时（未设置时长）',
  },
])

// ── 时间展示与环形进度 ────────────────────────────────────
const RING_RADIUS = 124
const RING_CIRC = 2 * Math.PI * RING_RADIUS

function clamp01(v: number): number {
  return Math.min(1, Math.max(0, v))
}

function formatSeconds(total: number): string {
  const safe = Math.max(0, Math.floor(total))
  const m = Math.floor(safe / 60)
  const s = safe % 60
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`
}

const displaySeconds = computed(() => {
  if (phase.value === 'break') return pomodoroStore.remainingSeconds ?? 0
  if (phase.value === 'idle') {
    return selectedMode.value === 2 && countdownAvailable.value
      ? Math.round(pomodoroStore.settings.focusMinutes * 60)
      : 0
  }
  return pomodoroStore.remainingSeconds ?? pomodoroStore.elapsedSeconds
})

/** 0..1，倒计时/休息为剩余比例（环随时间流逝排空）；null=无界（正计时呼吸环） */
const ringProgress = computed<number | null>(() => {
  if (phase.value === 'break') {
    return clamp01((pomodoroStore.remainingSeconds ?? 0) / Math.max(1, pomodoroStore.settings.breakMinutes * 60))
  }
  if (phase.value === 'idle') return selectedMode.value === 2 && countdownAvailable.value ? 1 : null
  const remaining = pomodoroStore.remainingSeconds
  const planned = pomodoroStore.session?.plannedSeconds
  if (remaining == null || !planned) return null
  return clamp01(remaining / planned)
})

const ringStroke = computed(() => (phase.value === 'break' ? 'var(--success)' : 'var(--accent)'))
const ringClass = computed(() =>
  phase.value === 'paused' ? 'ring-dim' : ringProgress.value == null ? 'ring-breath' : 'ring-progress',
)

const statusLabel = computed(() => {
  switch (phase.value) {
    case 'idle':
      return selectedMode.value === 2 && countdownAvailable.value ? '倒计时专注' : '正计时专注'
    case 'focusing':
      return pomodoroStore.session?.mode === 2 ? '专注中' : '专注中 · 正计时'
    case 'paused':
      return '已暂停'
    case 'break':
      return '休息中'
  }
})

// 自动流转提醒（Toast + 提示音）已上移到 AppShell 全局消费 lastAutoEvent，本组件不再重复处理

// ── 操作按钮 ──────────────────────────────────────────────
const pending = ref(false)
const confirmOpen = ref(false)

async function run(action: () => Promise<void>, failureMessage: string): Promise<void> {
  if (pending.value) return
  pending.value = true
  try {
    await action()
  } catch {
    toast.error(failureMessage)
  } finally {
    pending.value = false
  }
}

function start(): void {
  const mode: PomodoroMode = selectedMode.value === 2 && countdownAvailable.value ? 2 : 1
  void run(() => pomodoroStore.startFocus({ taskId: pomodoroStore.linkedTaskId, mode }), '开始专注失败，请重试')
}

function pause(): void {
  void run(() => pomodoroStore.pause(), '暂停失败，请重试')
}

function resume(): void {
  void run(() => pomodoroStore.resume(), '恢复失败，请重试')
}

// 结束确认弹窗的两个出口：完成=计入统计，放弃=中断不计入
function finish(kind: 'complete' | 'discard'): void {
  confirmOpen.value = false
  const seconds = pomodoroStore.elapsedSeconds
  void run(async () => {
    if (kind === 'complete') {
      await pomodoroStore.complete()
      toast.success(`本次专注 ${formatSeconds(seconds)} 已记录`)
    } else {
      await pomodoroStore.discard()
      toast.info('已放弃本次专注')
    }
  }, kind === 'complete' ? '结束失败，请重试' : '操作失败，请重试')
}

function skipBreak(): void {
  pomodoroStore.skipBreak()
}
</script>

<template>
  <div class="flex flex-col items-center">
    <!-- idle：正计时 / 倒计时模式选择 -->
    <div
      v-if="phase === 'idle'"
      class="mb-8 inline-flex rounded-[8px] bg-[var(--bg-subtle)] p-1"
    >
      <button
        v-for="m in modeOptions"
        :key="m.value"
        class="h-8 rounded-[8px] px-4 text-[13px] transition-colors duration-[var(--dur-micro)] ease-[var(--ease-micro)] disabled:pointer-events-none disabled:opacity-40"
        :class="
          selectedMode === m.value
            ? 'bg-[var(--bg-surface)] font-semibold text-[var(--text-strong)]'
            : 'text-[var(--text-muted)] hover:text-[var(--text)]'
        "
        :disabled="m.value === 2 && !countdownAvailable"
        @click="selectedMode = m.value"
      >
        {{ m.label }}
      </button>
    </div>

    <!-- 计时环 -->
    <div class="relative">
      <svg width="280" height="280" viewBox="0 0 280 280" class="-rotate-90">
        <circle cx="140" cy="140" :r="RING_RADIUS" fill="none" stroke="var(--border)" stroke-width="10" />
        <circle
          cx="140"
          cy="140"
          :r="RING_RADIUS"
          fill="none"
          :stroke="ringStroke"
          stroke-width="10"
          stroke-linecap="round"
          :stroke-dasharray="RING_CIRC"
          :stroke-dashoffset="ringProgress == null ? 0 : RING_CIRC * (1 - ringProgress)"
          :class="ringClass"
        />
      </svg>
      <div class="absolute inset-0 flex flex-col items-center justify-center">
        <Coffee v-if="phase === 'break'" :size="22" class="mb-3 text-[var(--success)]" />
        <p class="tnum font-mono text-[56px] font-semibold leading-none text-[var(--text-strong)]">
          {{ formatSeconds(displaySeconds) }}
        </p>
        <p class="mt-3 text-[13px] text-[var(--text-muted)]">{{ statusLabel }}</p>
      </div>
    </div>

    <!-- 操作区（按 phase 显隐）：全页唯一实心主按钮随状态流转，其余操作 ghost -->
    <div class="mt-8 flex h-8 items-center gap-2">
      <template v-if="phase === 'idle'">
        <Button variant="primary" class="px-6" :loading="pending" @click="start">
          <template #icon><Play :size="15" /></template>
          开始专注
        </Button>
      </template>
      <template v-else-if="phase === 'focusing'">
        <Button variant="primary" :disabled="pending" @click="pause">
          <template #icon><Pause :size="14" /></template>
          暂停
        </Button>
        <Button variant="ghost" :disabled="pending" @click="confirmOpen = true">
          <template #icon><Square :size="14" /></template>
          结束
        </Button>
      </template>
      <template v-else-if="phase === 'paused'">
        <Button variant="primary" :disabled="pending" @click="resume">
          <template #icon><Play :size="14" /></template>
          恢复
        </Button>
        <Button variant="ghost" :disabled="pending" @click="confirmOpen = true">
          <template #icon><X :size="14" /></template>
          放弃
        </Button>
      </template>
      <template v-else>
        <Button variant="secondary" @click="skipBreak">
          <template #icon><SkipForward :size="14" /></template>
          跳过休息
        </Button>
      </template>
    </div>

    <!-- 关联任务 -->
    <div class="mt-5">
      <TaskPicker />
    </div>

    <!-- 结束确认：完成=计入统计，放弃=中断不计入 -->
    <Dialog :open="confirmOpen" title="结束这次专注？" :width="400" @close="confirmOpen = false">
      <p class="text-[13px] leading-relaxed text-[var(--text-muted)]">
        已专注
        <span class="tnum font-mono text-[var(--text)]">{{ formatSeconds(pomodoroStore.elapsedSeconds) }}</span>
        。「完成并结束」会正常结束并计入统计；「放弃（中断）」会中断本次专注，不计入。
      </p>
      <template #footer>
        <Button variant="danger" :disabled="pending" @click="finish('discard')">放弃（中断）</Button>
        <Button variant="primary" :loading="pending" @click="finish('complete')">完成并结束</Button>
      </template>
    </Dialog>
  </div>
</template>

<style scoped>
.ring-progress { transition: stroke-dashoffset 1s linear; }
.ring-breath { animation: ring-breath 3.2s var(--ease-view) infinite; }
.ring-dim { opacity: 0.35; transition: opacity var(--dur-view) var(--ease-view); }
@keyframes ring-breath {
  0%, 100% { opacity: 0.3; }
  50% { opacity: 0.85; }
}
</style>
