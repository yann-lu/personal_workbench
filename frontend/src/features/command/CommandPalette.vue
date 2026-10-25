<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, type Component } from 'vue'
import { useRouter } from 'vue-router'
import {
  CornerDownLeft,
  FilePlus2,
  Home,
  Inbox,
  Moon,
  Search,
  Sun,
  Timer,
} from 'lucide-vue-next'
import { useUiStore } from '@/stores/ui'
import { useProjectStore } from '@/entities/project/store'
import { useTaskStore } from '@/entities/task/store'
import { useInboxStore } from '@/entities/inbox/store'
import { useThemeStore } from '@/stores/theme'
import { useToastStore } from '@/shared/ui/toast-store'

const uiStore = useUiStore()
const projectStore = useProjectStore()
const taskStore = useTaskStore()
const inboxStore = useInboxStore()
const themeStore = useThemeStore()
const toastStore = useToastStore()
const router = useRouter()

const query = ref('')
const activeIndex = ref(0)
const inputRef = ref<HTMLInputElement | null>(null)

interface CmdEntry {
  id: string
  kind: 'project' | 'task' | 'action'
  title: string
  subtitle: string
  /** 可选：覆盖 kind 默认图标 */
  icon?: Component
  run: () => void
}

function fuzzyMatch(text: string, q: string): boolean {
  if (!q) return true
  const t = text.toLowerCase()
  let i = 0
  for (const ch of t) {
    if (ch === q[i].toLowerCase()) i++
    if (i === q.length) return true
  }
  return false
}

const entries = computed<CmdEntry[]>(() => {
  const q = query.value.trim()
  const list: CmdEntry[] = []

  // 快速捕获：有输入时首条固定为「记到收件箱」，排在项目/任务搜索结果之前
  if (q) {
    list.push({
      id: 'a-inbox-capture',
      kind: 'action',
      title: `把「${q}」记到收件箱`,
      subtitle: '收件箱 · 稍后整理',
      icon: Inbox,
      run: async () => {
        try {
          await inboxStore.capture(q)
          toastStore.success('已记到收件箱')
        } catch {
          toastStore.error('记录失败，请稍后重试')
        }
      },
    })
  }

  const projects = projectStore.active.slice().sort((a, b) => {
    const ra = uiStore.recent.indexOf(a.id)
    const rb = uiStore.recent.indexOf(b.id)
    if (ra === -1 && rb === -1) return a.sort - b.sort
    if (ra === -1) return 1
    if (rb === -1) return -1
    return ra - rb
  })

  for (const project of projects) {
    if (fuzzyMatch(project.name, q)) {
      list.push({
        id: `p-${project.id}`,
        kind: 'project',
        title: project.name,
        subtitle: '项目',
        run: () => {
          uiStore.pushRecent(project.id)
          router.push(`/p/${project.id}`)
        },
      })
    }
  }

  for (const project of projects) {
    for (const task of taskStore.tasks(project.id)) {
      if (fuzzyMatch(task.title, q)) {
        list.push({
          id: `t-${task.id}`,
          kind: 'task',
          title: task.title,
          subtitle: project.name,
          run: () => {
            uiStore.pushRecent(project.id)
            router.push(`/p/${project.id}/task/${task.id}`)
          },
        })
      }
    }
  }

  const actions: CmdEntry[] = [
    {
      id: 'a-new-task',
      kind: 'action',
      title: '新建任务',
      subtitle: '在当前项目中创建',
      run: async () => {
        const recentId = uiStore.recent[0] ?? projects[0]?.id
        if (!recentId) {
          toastStore.error('请先创建项目')
          return
        }
        const task = await taskStore.create(recentId, { title: '未命名任务' })
        router.push(`/p/${recentId}/task/${task.id}`)
      },
    },
    {
      id: 'a-home',
      kind: 'action',
      title: '回到首页',
      subtitle: '跳转最近项目',
      run: () => router.push('/'),
    },
    {
      id: 'a-pomodoro',
      kind: 'action',
      title: '打开专注页',
      subtitle: '专注计时',
      icon: Timer,
      run: () => router.push('/pomodoro'),
    },
    {
      id: 'a-theme',
      kind: 'action',
      title: themeStore.mode === 'light' ? '切换深色主题' : '切换浅色主题',
      subtitle: '外观',
      run: () => themeStore.toggle(),
    },
  ]
  const matchingActions = actions.filter((a) => fuzzyMatch(a.title, q))
  if (!q) {
    return [...matchingActions, ...list].slice(0, 40)
  }
  return [...list, ...matchingActions].slice(0, 40)
})

function reset() {
  query.value = ''
  activeIndex.value = 0
}

async function openPalette() {
  reset()
  await nextTick()
  inputRef.value?.focus()
}

function close() {
  uiStore.closeCommandPalette()
}

function executeSelected() {
  const entry = entries.value[activeIndex.value]
  if (!entry) return
  close()
  entry.run()
}

function onKeydown(e: KeyboardEvent) {
  if (e.key === 'ArrowDown') {
    e.preventDefault()
    activeIndex.value = Math.min(entries.value.length - 1, activeIndex.value + 1)
  } else if (e.key === 'ArrowUp') {
    e.preventDefault()
    activeIndex.value = Math.max(0, activeIndex.value - 1)
  } else if (e.key === 'Enter') {
    e.preventDefault()
    executeSelected()
  } else if (e.key === 'Escape') {
    close()
  }
}

function globalKey(e: KeyboardEvent) {
  if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
    e.preventDefault()
    uiStore.openCommandPalette()
  }
}

import { watch } from 'vue'
watch(() => uiStore.commandPaletteOpen, (open) => {
  if (open) void openPalette()
})
watch(query, () => (activeIndex.value = 0))

onMounted(() => document.addEventListener('keydown', globalKey))
onBeforeUnmount(() => document.removeEventListener('keydown', globalKey))

const kindIcons = { project: Home, task: FilePlus2, action: CornerDownLeft }
</script>

<template>
  <Teleport to="body">
    <Transition name="cmdk">
      <div
        v-if="uiStore.commandPaletteOpen"
        class="fixed inset-0 z-[160] flex items-start justify-center p-4 pt-[14vh]"
        @pointerdown.self="close"
      >
        <div class="absolute inset-0 bg-black/25 backdrop-blur-[2px]" />
        <div
          class="relative w-full max-w-[600px] overflow-hidden rounded-[16px] border border-[var(--border)] bg-[var(--bg-surface)] shadow-[var(--shadow-pop)] anim-pop"
        >
          <div class="flex items-center gap-2.5 border-b border-[var(--border)] px-4 h-12">
            <Search :size="17" class="text-[var(--text-muted)]" />
            <input
              ref="inputRef"
              v-model="query"
              class="flex-1 bg-transparent text-[14.5px] outline-none placeholder:text-[var(--text-faint)]"
              placeholder="搜索项目、任务，或输入命令…"
              @keydown="onKeydown"
            />
            <kbd class="rounded-[8px] border border-[var(--border)] bg-[var(--bg-subtle)] px-1.5 py-0.5 text-[11px] text-[var(--text-muted)]">ESC</kbd>
          </div>

          <div class="max-h-[46vh] overflow-y-auto p-1.5">
            <button
              v-for="(entry, i) in entries"
              :key="entry.id"
              class="flex w-full items-center gap-3 rounded-[8px] px-3 h-10 text-left transition-colors"
              :class="i === activeIndex ? 'bg-[var(--bg-selected)]' : ''"
              @mousemove="activeIndex = i"
              @click="entry.run(); close()"
            >
              <component
                :is="entry.icon ?? kindIcons[entry.kind]"
                :size="15"
                :class="i === activeIndex ? 'text-[var(--accent)]' : 'text-[var(--text-faint)]'"
              />
              <span class="flex-1 truncate text-[13px]" :class="i === activeIndex ? 'font-semibold text-[var(--text-strong)]' : 'text-[var(--text)]'">
                {{ entry.title }}
              </span>
              <span class="text-[12px] text-[var(--text-faint)]">{{ entry.subtitle }}</span>
            </button>
            <p v-if="entries.length === 0" class="py-10 text-center text-[13px] text-[var(--text-faint)]">
              没有匹配的结果
            </p>
          </div>

          <div class="flex items-center gap-3 border-t border-[var(--border)] px-4 py-2 text-[11px] text-[var(--text-faint)]">
            <span class="flex items-center gap-1">↑↓ 选择</span>
            <span class="flex items-center gap-1">↵ 执行</span>
            <span class="flex-1" />
            <component :is="themeStore.mode === 'light' ? Moon : Sun" :size="12" />
          </div>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.cmdk-enter-active,
.cmdk-leave-active {
  transition: opacity var(--dur-pop) var(--ease-out);
}
.cmdk-enter-from,
.cmdk-leave-to {
  opacity: 0;
}
</style>
