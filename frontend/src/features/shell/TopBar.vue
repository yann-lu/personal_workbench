<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Coffee, Pause, Search } from 'lucide-vue-next'
import { useTaskStore } from '@/entities/task/store'
import { usePomodoroStore } from '@/stores/pomodoro'
import { useUiStore } from '@/stores/ui'
import { useSessionStore } from '@/stores/session'
import Dropdown from '@/shared/ui/Dropdown.vue'
import type { DropdownItem } from '@/shared/ui/Dropdown.vue'
import { LogOut, Settings as SettingsIcon } from 'lucide-vue-next'
import { useThemeStore } from '@/stores/theme'
import { Moon, Sun } from 'lucide-vue-next'

const router = useRouter()
const taskStore = useTaskStore()
const pomodoroStore = usePomodoroStore()
const uiStore = useUiStore()
const sessionStore = useSessionStore()
const themeStore = useThemeStore()

const profileMenuOpen = ref(false)

// ── 进行中 mini 倒计时：点击进入专注页，idle 时不渲染 ─────
function formatMiniSeconds(total: number): string {
  const safe = Math.max(0, Math.floor(total))
  const m = Math.floor(safe / 60)
  const s = safe % 60
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`
}

const miniPomodoro = computed<{
  phase: 'focusing' | 'paused' | 'break'
  time: string
  taskTitle: string | null
} | null>(() => {
  const phase = pomodoroStore.phase
  if (phase === 'idle') return null
  const seconds =
    phase === 'break'
      ? (pomodoroStore.remainingSeconds ?? 0)
      : (pomodoroStore.remainingSeconds ?? pomodoroStore.elapsedSeconds)
  // 专注与暂停同属一个会话，任务名都展示
  const linkedTask =
    (phase === 'focusing' || phase === 'paused') && pomodoroStore.linkedTaskId
      ? taskStore.getTask(pomodoroStore.linkedTaskId)
      : undefined
  return { phase, time: formatMiniSeconds(seconds), taskTitle: linkedTask?.title ?? null }
})

const profileItems: DropdownItem[] = [
  { key: 'settings', label: '设置', icon: SettingsIcon },
  {
    key: 'theme',
    label: themeStore.mode === 'light' ? '切换深色' : '切换浅色',
    icon: themeStore.mode === 'light' ? Moon : Sun,
  },
  { key: 'logout', label: '退出登录', icon: LogOut, danger: true, divider: true },
]

async function onProfileSelect(key: string) {
  if (key === 'settings') void router.push('/settings')
  else if (key === 'theme') themeStore.toggle()
  else if (key === 'logout') {
    sessionStore.logout()
    await router.replace('/login')
  }
}

const initials = computed(() =>
  (sessionStore.user?.nickname || sessionStore.user?.username || 'U').slice(0, 1).toUpperCase(),
)
</script>

<template>
  <!-- 全局顶栏：搜索 / 迷你专注计时 / 账户。项目与模块相关的操作各自归位（项目在侧栏，新建任务在任务页工具栏） -->
  <header class="z-30 flex h-14 shrink-0 items-center gap-3 border-b border-[var(--border)] bg-[var(--bg-toolbar)] px-4">
    <!-- 移动端品牌位：桌面端品牌在侧栏头部 -->
    <button class="flex items-center gap-2 md:hidden" @click="router.push('/')">
      <span class="flex h-8 w-8 items-center justify-center rounded-[9px] bg-[var(--accent)] text-[var(--accent-contrast)]">
        <svg width="16" height="16" viewBox="0 0 16 16" fill="none">
          <rect x="1.5" y="1.5" width="5.5" height="5.5" rx="1.8" fill="currentColor" opacity="0.55" />
          <rect x="9" y="1.5" width="5.5" height="5.5" rx="1.8" fill="currentColor" opacity="0.95" />
          <rect x="1.5" y="9" width="5.5" height="5.5" rx="1.8" fill="currentColor" opacity="0.95" />
          <rect x="9" y="9" width="5.5" height="5.5" rx="1.8" fill="currentColor" opacity="0.55" />
        </svg>
      </span>
      <span class="text-[14px] font-bold tracking-tight text-[var(--text-strong)]">Workbench</span>
    </button>

    <button
      class="group flex h-9 flex-1 items-center gap-2.5 rounded-[8px] border border-[var(--border)] bg-[var(--bg-subtle)] px-3 text-[13px] text-[var(--text-muted)] transition-all duration-[var(--dur-micro)] ease-[var(--ease-micro)] hover:border-[var(--border-strong)] hover:bg-[var(--bg-hover)] max-w-[440px] focus-visible:border-[var(--accent)]"
      aria-label="搜索"
      @click="uiStore.openCommandPalette()"
    >
      <Search :size="15" class="shrink-0 transition-colors group-hover:text-[var(--text)]" />
      <span class="hidden flex-1 truncate text-left sm:block">搜索项目、任务，或执行命令…</span>
      <kbd class="ml-auto hidden rounded-[5px] border border-[var(--border)] bg-[var(--bg-surface)] px-1.5 py-0.5 text-[11px] font-medium tnum text-[var(--text-muted)] md:block">⌘K</kbd>
    </button>

    <div class="flex-1" />

    <!-- 迷你专注计时：专注/暂停/休息常驻展示，全局可达 -->
    <button
      v-if="miniPomodoro"
      class="flex h-9 shrink-0 items-center gap-2 rounded-[8px] border border-[var(--border)] bg-[var(--bg-subtle)] px-3 transition-all duration-[var(--dur-micro)] ease-[var(--ease-micro)] hover:border-[var(--border-strong)]"
      title="查看专注计时"
      @click="router.push('/pomodoro')"
    >
      <span v-if="miniPomodoro.phase === 'focusing'" class="relative flex h-2 w-2 shrink-0">
        <span class="absolute inline-flex h-full w-full animate-ping rounded-full bg-[var(--success)] opacity-60"></span>
        <span class="relative inline-flex h-2 w-2 rounded-full bg-[var(--success)]"></span>
      </span>
      <Pause v-else-if="miniPomodoro.phase === 'paused'" :size="13" class="shrink-0 text-[var(--warning)]" />
      <Coffee v-else :size="13" class="shrink-0 text-[var(--success)]" />
      <span class="font-mono text-[12.5px] font-medium leading-none text-[var(--text-strong)] tabular-nums">{{ miniPomodoro.time }}</span>
      <span
        v-if="miniPomodoro.taskTitle"
        class="hidden max-w-[110px] truncate text-[12px] text-[var(--text-muted)] lg:block"
      >
        {{ miniPomodoro.taskTitle }}
      </span>
    </button>

    <Dropdown
      :open="profileMenuOpen"
      placement="bottom-end"
      :items="profileItems"
      @close="profileMenuOpen = false"
      @select="onProfileSelect"
    >
      <template #trigger>
        <button
          class="flex h-9 w-9 items-center justify-center rounded-full bg-[var(--accent)] text-[13px] font-bold text-[var(--accent-contrast)] transition-transform duration-[var(--dur-micro)] ease-[var(--ease-spring)] hover:opacity-90 active:scale-95"
          @click="profileMenuOpen = true"
        >
          {{ initials }}
        </button>
      </template>
    </Dropdown>
  </header>
</template>
