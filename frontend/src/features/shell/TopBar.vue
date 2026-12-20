<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { MODULE_DEFS } from '@/shared/lib/menu'
import { useProjectStore } from '@/entities/project/store'
import { ChevronRight, Search, House } from 'lucide-vue-next'
import { useSessionStore } from '@/stores/session'
import Dropdown from '@/shared/ui/Dropdown.vue'
import type { DropdownItem } from '@/shared/ui/Dropdown.vue'
import { LogOut, Settings as SettingsIcon } from 'lucide-vue-next'
import { useThemeStore } from '@/stores/theme'
import { Moon, Sun } from 'lucide-vue-next'

const router = useRouter()
const sessionStore = useSessionStore()
const themeStore = useThemeStore()

const profileMenuOpen = ref(false)

const route = useRoute()
const projects = useProjectStore()
const title = computed(() => {
  if (route.params.projectId) return projects.getById(String(route.params.projectId))?.name || '项目任务'
  if (route.name === 'today') return '今日'
  if (route.name === 'inbox') return '收件箱'
  return MODULE_DEFS.find(item => item.key === route.name)?.name || '总览'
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
  <header class="z-30 flex h-16 shrink-0 items-center gap-4 border-b border-line bg-surface px-4 md:px-7">
    <nav class="flex min-w-0 flex-1 items-center gap-2 text-[13px] text-muted" aria-label="面包屑">
      <button class="flex shrink-0 items-center gap-2 hover:text-accent" aria-label="返回工作台" @click="router.push('/')">
        <House :size="16" /><span class="hidden sm:block">工作台</span>
      </button>
      <ChevronRight :size="14" class="shrink-0 text-faint"/>
      <span class="truncate font-semibold text-strong" aria-current="page">{{ title }}</span>
      <template v-if="route.name === 'task-detail'">
        <ChevronRight :size="14" />任务详情
      </template>
    </nav>
    <button class="flex h-9 items-center gap-2 rounded-lg border border-line bg-app px-3 text-[13px] text-muted transition-colors hover:border-line-strong sm:w-64"
      aria-label="搜索" @click="router.push('/search')">
      <Search :size="16" /><span class="hidden sm:block">搜索任务、问题或资源</span>
    </button>
    <span class="h-5 w-px bg-line" />
    <Dropdown
      :open="profileMenuOpen"
      placement="bottom-end"
      :items="profileItems"
      @close="profileMenuOpen = false"
      @select="onProfileSelect"
    >
      <template #trigger>
        <button
          aria-label="账户菜单" class="flex h-9 w-9 items-center justify-center rounded-full bg-[var(--accent)] text-[13px] font-bold text-[var(--accent-contrast)] transition-transform duration-[var(--dur-micro)] ease-[var(--ease-spring)] hover:opacity-90 active:scale-95"
          @click="profileMenuOpen = true"
        >
          {{ initials }}
        </button>
      </template>
    </Dropdown>
  </header>
</template>
