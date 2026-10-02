<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ChevronDown, Plus, Search } from 'lucide-vue-next'
import { useProjectStore } from '@/entities/project/store'
import { useTaskStore } from '@/entities/task/store'
import { useUiStore } from '@/stores/ui'
import { useSessionStore } from '@/stores/session'
import { useToastStore } from '@/shared/ui/toast-store'
import Dropdown from '@/shared/ui/Dropdown.vue'
import type { DropdownItem } from '@/shared/ui/Dropdown.vue'
import { LogOut, Settings as SettingsIcon } from 'lucide-vue-next'
import { useThemeStore } from '@/stores/theme'
import { Moon, Sun } from 'lucide-vue-next'

const route = useRoute()
const router = useRouter()
const projectStore = useProjectStore()
const taskStore = useTaskStore()
const uiStore = useUiStore()
const sessionStore = useSessionStore()
const toastStore = useToastStore()
const themeStore = useThemeStore()

const switchOpen = ref(false)
const profileMenuOpen = ref(false)

const projectId = computed(() =>
  typeof route.params.projectId === 'string' ? route.params.projectId : null,
)
const currentProject = computed(() =>
  projectId.value ? projectStore.getById(projectId.value) : undefined,
)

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
  if (key === 'settings') router.push('/settings')
  else if (key === 'theme') themeStore.toggle()
  else if (key === 'logout') {
    sessionStore.logout()
    router.replace('/login')
  }
}

async function newTask() {
  if (!projectId.value) {
    toastStore.error('请先选择一个项目')
    return
  }
  const task = await taskStore.create(projectId.value, { title: '未命名任务' })
  if (route.name === 'project' || route.name === 'project-view') {
    // stay; table shows new row
  }
  router.push(`/p/${projectId.value}/task/${task.id}`)
}

function switchTo(key: string) {
  router.push(`/p/${key}`)
}

const initials = computed(() =>
  (sessionStore.user?.nickname || sessionStore.user?.username || 'U').slice(0, 1).toUpperCase(),
)
</script>

<template>
  <header class="z-30 flex h-13 shrink-0 items-center gap-3 border-b border-[var(--border)] bg-[var(--bg-surface)] px-3 h-[52px]">
    <button class="flex items-center gap-2 pl-1 pr-2" @click="router.push('/')">
      <span class="flex h-7 w-7 items-center justify-center rounded-[9px] bg-[var(--accent)] text-[var(--accent-contrast)]">
        <svg width="15" height="15" viewBox="0 0 16 16" fill="none">
          <rect x="1.5" y="1.5" width="5.5" height="5.5" rx="1.6" fill="currentColor" opacity="0.55" />
          <rect x="9" y="1.5" width="5.5" height="5.5" rx="1.6" fill="currentColor" opacity="0.85" />
          <rect x="1.5" y="9" width="5.5" height="5.5" rx="1.6" fill="currentColor" opacity="0.85" />
          <rect x="9" y="9" width="5.5" height="5.5" rx="1.6" fill="currentColor" opacity="0.55" />
        </svg>
      </span>
      <span class="hidden text-[13.5px] font-semibold tracking-tight text-[var(--text-strong)] md:block">Workbench</span>
    </button>

    <Dropdown
      :open="switchOpen"
      placement="bottom-start"
      :width="224"
      @close="switchOpen = false"
      @select="switchTo"
    >
      <template #trigger>
        <button
          class="flex h-8 items-center gap-1.5 rounded-[9px] px-2 text-[13.5px] font-medium text-[var(--text-strong)] hover:bg-[var(--bg-hover)] transition-colors"
          @click="switchOpen = true"
        >
          <span class="max-w-[160px] truncate">{{ currentProject?.name ?? '选择项目' }}</span>
          <ChevronDown :size="14" class="text-[var(--text-muted)]" />
        </button>
      </template>
      <div class="max-h-[320px] overflow-y-auto">
        <button
          v-for="project in projectStore.active"
          :key="project.id"
          class="flex w-full items-center gap-2 rounded-[8px] px-2.5 h-8 text-[13px] hover:bg-[var(--bg-hover)]"
          @click="switchTo(project.id)"
        >
          {{ project.name }}
        </button>
      </div>
    </Dropdown>

    <button
      class="group flex h-8 flex-1 items-center gap-2 rounded-[9px] border border-[var(--border)] bg-[var(--bg-subtle)] px-2.5 text-[13px] text-[var(--text-muted)] transition-all hover:border-[var(--border-strong)] max-w-[420px]"
      @click="uiStore.openCommandPalette()"
    >
      <Search :size="14" />
      <span class="flex-1 text-left">搜索项目、任务，或执行命令…</span>
      <kbd class="hidden rounded-[5px] border border-[var(--border)] bg-[var(--bg-surface)] px-1.5 py-0.5 text-[11px] tnum sm:block">⌘K</kbd>
    </button>

    <div class="flex-1" />

    <button
      class="flex h-8 items-center gap-1.5 rounded-[9px] bg-[var(--accent)] px-3 text-[13px] font-medium text-[var(--accent-contrast)] transition-all hover:bg-[var(--accent-hover)] active:scale-[0.97]"
      @click="newTask"
    >
      <Plus :size="15" />
      <span class="hidden sm:block">新建任务</span>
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
          class="flex h-8 w-8 items-center justify-center rounded-full bg-[var(--accent-soft)] text-[13px] font-semibold text-[var(--accent)] transition-transform active:scale-95"
          @click="profileMenuOpen = true"
        >
          {{ initials }}
        </button>
      </template>
    </Dropdown>
  </header>
</template>
