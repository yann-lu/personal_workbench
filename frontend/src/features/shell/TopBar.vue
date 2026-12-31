<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ChevronRight, House, LogOut, MessageSquareText, Moon, Search, Settings as SettingsIcon, Sun } from 'lucide-vue-next'
import { useProjectStore } from '@/entities/project/store'
import { useSessionStore } from '@/stores/session'
import { useStewardStore } from '@/stores/steward'
import { useThemeStore } from '@/stores/theme'
import { useUiStore } from '@/stores/ui'
import { useWorkbenchMetaStore } from '@/stores/workbench-meta'
import Dropdown from '@/shared/ui/Dropdown.vue'
import type { DropdownItem } from '@/shared/ui/Dropdown.vue'

const router = useRouter()
const route = useRoute()
const projectStore = useProjectStore()
const sessionStore = useSessionStore()
const stewardStore = useStewardStore()
const themeStore = useThemeStore()
const uiStore = useUiStore()
const metaStore = useWorkbenchMetaStore()

const profileMenuOpen = ref(false)

const shortcutKey = computed(() => {
  const platform = navigator.platform || ''
  return /Mac|iPhone|iPad/.test(platform) ? '⌘ K' : 'Ctrl K'
})

const title = computed(() => {
  if (route.params.projectId) {
    const projectName = projectStore.getById(String(route.params.projectId))?.name || '项目'
    return route.params.taskId ? `${projectName} · 任务` : projectName
  }
  if (route.name === 'issue-detail') {
    const titleText = metaStore.issueTitle(Number(route.params.id))
    return titleText || '问题详情'
  }
  if (route.name === 'assistant' || route.name === 'tracebot') return '排查助手'
  if (route.name === 'steward') return '工作台助手'
  if (route.name === 'requirements') return '需求'
  if (route.name === 'issues') return '问题'
  if (route.name === 'knowledge') return '知识库'
  if (route.name === 'learning') return '学习'
  if (route.name === 'toolbox') return 'AI 工具箱'
  if (route.name === 'work') return '工作'
  if (route.name === 'today') return '今日任务'
  if (route.name === 'inbox') return '收件箱'
  if (route.name === 'resources') return '资源'
  if (route.name === 'local-library') return '本地 Markdown'
  if (route.name === 'search') return '统一搜索'
  if (route.name === 'capabilities') return '能力库'
  if (route.name === 'settings') return '设置'
  return '今天'
})

const profileItems = computed<DropdownItem[]>(() => [
  { key: 'settings', label: '设置', icon: SettingsIcon },
  {
    key: 'theme',
    label: themeStore.mode === 'light' ? '切换深色' : '切换浅色',
    icon: themeStore.mode === 'light' ? Moon : Sun,
  },
  { key: 'logout', label: '退出登录', icon: LogOut, danger: true, divider: true },
])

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
  <header class="v2-topbar">
    <nav class="flex min-w-0 flex-1 items-center gap-2 text-[13px]" aria-label="面包屑">
      <button
        class="flex shrink-0 items-center gap-2 rounded-lg px-2 py-1.5 text-[var(--text-muted)] transition-colors hover:bg-[var(--bg-hover)] hover:text-[var(--text-strong)]"
        aria-label="返回今天"
        @click="router.push('/')"
      >
        <House :size="16" />
      </button>
      <ChevronRight :size="14" class="shrink-0 text-[var(--text-faint)]" />
      <span class="truncate font-semibold text-[var(--text-strong)]" aria-current="page">{{ title }}</span>
    </nav>

    <button
      class="v2-search-trigger"
      aria-label="全局搜索，快捷键 Command 或 Control 加 K"
      @click="uiStore.openCommandPalette()"
    >
      <Search :size="16" />
      <span class="v2-search-label">搜索问题、需求、任务、笔记…</span>
      <kbd class="v2-keycap">{{ shortcutKey }}</kbd>
    </button>

    <button
      class="v2-steward-trigger"
      title="打开工作台助手"
      aria-label="打开工作台助手"
      @click="stewardStore.openDrawer()"
    >
      <MessageSquareText :size="16" />
      <span class="v2-steward-label">工作台助手</span>
    </button>

    <button
      class="v2-top-icon"
      :title="themeStore.mode === 'light' ? '切换深色' : '切换浅色'"
      :aria-label="themeStore.mode === 'light' ? '切换深色' : '切换浅色'"
      @click="themeStore.toggle()"
    >
      <Moon v-if="themeStore.mode === 'light'" :size="17" />
      <Sun v-else :size="17" />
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
          aria-label="账户菜单"
          class="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-[var(--accent)] text-[12px] font-bold text-[var(--accent-contrast)] transition-transform hover:opacity-90 active:scale-95"
          @click="profileMenuOpen = true"
        >
          {{ initials }}
        </button>
      </template>
    </Dropdown>
  </header>
</template>

<style scoped>
.v2-topbar {
  z-index: 30;
  display: flex;
  height: 64px;
  flex: 0 0 64px;
  align-items: center;
  gap: 10px;
  padding: 0 clamp(16px, 2.5vw, 34px);
  border-bottom: 1px solid var(--border);
  background: var(--bg-app);
}
.v2-search-trigger {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
  height: 36px;
  padding: 0 8px 0 11px;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: var(--bg-surface);
  color: var(--text-muted);
  text-align: left;
  font-size: 12.5px;
  transition: border-color 140ms ease, background-color 140ms ease, color 140ms ease;
}
.v2-search-trigger:hover {
  border-color: var(--border-strong);
  background: var(--bg-surface);
  color: var(--text);
}
.v2-search-trigger > svg {
  flex: none;
}
.v2-search-label {
  width: clamp(130px, 20vw, 240px);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.v2-keycap {
  display: inline-flex;
  align-items: center;
  height: 22px;
  padding: 0 6px;
  flex: none;
  border: 1px solid var(--border);
  border-radius: 6px;
  background: var(--bg-app);
  color: var(--text-faint);
  font-family: var(--font-mono);
  font-size: 10px;
  letter-spacing: -0.02em;
}
.v2-top-icon {
  display: grid;
  place-items: center;
  width: 36px;
  height: 36px;
  flex: none;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: var(--bg-surface);
  color: var(--text-muted);
  transition: border-color 140ms ease, color 140ms ease;
}
.v2-top-icon:hover {
  border-color: var(--border-strong);
  color: var(--text-strong);
}
.v2-steward-trigger {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  height: 36px;
  padding: 0 11px;
  flex: none;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: var(--bg-surface);
  color: var(--text-muted);
  font-size: 12.5px;
  font-weight: 600;
  transition: border-color 140ms ease, color 140ms ease, background-color 140ms ease;
}
.v2-steward-trigger:hover {
  border-color: var(--border-strong);
  background: var(--bg-hover);
  color: var(--text-strong);
}
@media (max-width: 640px) {
  .v2-topbar {
    gap: 6px;
    padding: 0 12px;
  }
  .v2-search-trigger {
    padding: 0 8px;
  }
  .v2-search-label,
  .v2-keycap {
    display: none;
  }
  .v2-steward-trigger {
    width: 36px;
    padding: 0;
  }
  .v2-steward-label {
    display: none;
  }
}
@media (min-width: 641px) and (max-width: 900px) {
  .v2-steward-trigger {
    width: 36px;
    padding: 0;
  }
  .v2-steward-label {
    display: none;
  }
}
</style>
