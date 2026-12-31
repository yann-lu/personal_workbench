<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch, type Component } from 'vue'
import { useRouter } from 'vue-router'
import {
  Bug,
  ClipboardList,
  CornerDownLeft,
  FileText,
  Folder,
  Link2,
  ListChecks,
  Moon,
  Plus,
  Search,
  Sun,
  Wrench,
} from 'lucide-vue-next'
import { useUiStore } from '@/stores/ui'
import { useProjectStore } from '@/entities/project/store'
import { useThemeStore } from '@/stores/theme'
import { workbenchApi, type CloudHit } from '@/entities/workbench/api'
import { getDesktopBridge, type LocalHit } from '@/shared/lib/desktop'
import { getToken } from '@/shared/lib/http'

const uiStore = useUiStore()
const projectStore = useProjectStore()
const themeStore = useThemeStore()
const router = useRouter()
const bridge = getDesktopBridge()

const query = ref('')
const activeIndex = ref(0)
const inputRef = ref<HTMLInputElement | null>(null)
const cloudEnabled = ref(!bridge)
const cloudHits = ref<CloudHit[]>([])
const localHits = ref<LocalHit[]>([])
const searching = ref(false)
const cloudError = ref('')
const localError = ref('')
let debounceTimer: number | undefined
let requestSeq = 0

interface CmdEntry {
  id: string
  kind: 'issue' | 'requirement' | 'task' | 'project' | 'resource' | 'note' | 'action'
  title: string
  subtitle: string
  excerpt?: string
  icon: Component
  run: () => void | Promise<void>
}

function fuzzyMatch(text: string, q: string): boolean {
  if (!q) return true
  const normalized = text.toLowerCase()
  const term = q.toLowerCase()
  if (normalized.includes(term)) return true
  let i = 0
  for (const ch of normalized) {
    if (ch === term[i]) i++
    if (i === term.length) return true
  }
  return false
}

function openCloudHit(hit: CloudHit): void {
  if (hit.source === 'project') void router.push(`/p/${hit.id}`)
  else if (hit.source === 'task' && hit.projectId) void router.push(`/p/${hit.projectId}/task/${hit.id}`)
  else if (hit.source === 'requirement') void router.push(`/requirements/${hit.id}`)
  else if (hit.source === 'issue') void router.push(`/issues/${hit.id}`)
  else if (hit.source === 'resource') void router.push('/resources')
}

const sourceLabels: Record<CloudHit['source'], string> = {
  project: '项目',
  task: '任务',
  requirement: '需求',
  issue: '问题',
  resource: '资源',
}

const sourceIcons: Record<CloudHit['source'], Component> = {
  project: Folder,
  task: ListChecks,
  requirement: ClipboardList,
  issue: Bug,
  resource: Link2,
}

const sourcePriority: Record<CloudHit['source'], number> = {
  issue: 0,
  requirement: 1,
  task: 2,
  project: 3,
  resource: 4,
}

const entries = computed<CmdEntry[]>(() => {
  const q = query.value.trim()
  const list: CmdEntry[] = []

  if (!q) {
    const actions: CmdEntry[] = [
      {
        id: 'a-new-issue',
        kind: 'action',
        title: '记录问题',
        subtitle: '工作 · 问题记录',
        icon: Bug,
        run: () => router.push('/issues?new=1'),
      },
      {
        id: 'a-new-req',
        kind: 'action',
        title: '记录需求',
        subtitle: '工作 · 需求',
        icon: ClipboardList,
        run: () => router.push('/requirements?new=1'),
      },
      {
        id: 'a-learning',
        kind: 'action',
        title: '打开学习',
        subtitle: '一句话生成学习计划',
        icon: FileText,
        run: () => router.push('/learning'),
      },
      {
        id: 'a-toolbox',
        kind: 'action',
        title: '打开 AI 工具箱',
        subtitle: 'Skill / MCP / 项目 / 评测',
        icon: Wrench,
        run: () => router.push('/toolbox'),
      },
      {
        id: 'a-theme',
        kind: 'action',
        title: themeStore.mode === 'light' ? '切换深色主题' : '切换浅色主题',
        subtitle: '外观',
        icon: themeStore.mode === 'light' ? Moon : Sun,
        run: () => themeStore.toggle(),
      },
    ]
    return actions
  }

  for (const hit of [...cloudHits.value].sort((a, b) => sourcePriority[a.source] - sourcePriority[b.source])) {
    list.push({
      id: `c-${hit.source}-${hit.id}`,
      kind: hit.source,
      title: hit.title,
      subtitle: [sourceLabels[hit.source], hit.context].filter(Boolean).join(' · '),
      excerpt: hit.excerpt,
      icon: sourceIcons[hit.source],
      run: () => openCloudHit(hit),
    })
  }

  for (const hit of localHits.value) {
    list.push({
      id: `l-${hit.id}`,
      kind: 'note',
      title: hit.title,
      subtitle: `${hit.kind === 'work' ? '工作笔记' : '学习笔记'} · ${hit.root}`,
      excerpt: hit.excerpt,
      icon: FileText,
      run: () => {
        void router.push({ path: '/local-library', query: { note: hit.id, from: '/' } })
      },
    })
  }

  const projectMatches = projectStore.active
    .filter((project) => fuzzyMatch(project.name, q))
    .slice(0, 4)
    .map<CmdEntry>((project) => ({
      id: `p-${project.id}`,
      kind: 'project',
      title: project.name,
      subtitle: '项目',
      icon: Folder,
      run: () => {
        void router.push(`/p/${project.id}`)
      },
    }))
  const existing = new Set(list.map((entry) => `${entry.kind}:${entry.title}`))
  for (const entry of projectMatches) {
    if (!existing.has(`${entry.kind}:${entry.title}`)) list.push(entry)
  }

  return list
})

async function runSearch(term: string): Promise<void> {
  const seq = ++requestSeq
  cloudError.value = ''
  localError.value = ''
  if (!term) {
    cloudHits.value = []
    localHits.value = []
    searching.value = false
    return
  }
  searching.value = true
  const jobs: Promise<void>[] = []
  if (cloudEnabled.value) {
    jobs.push(
      workbenchApi
        .search(term)
        .then((hits) => {
          if (seq === requestSeq) cloudHits.value = hits
        })
        .catch(() => {
          if (seq === requestSeq) {
            cloudHits.value = []
            cloudError.value = '云端搜索暂不可用'
          }
        }),
    )
  } else {
    cloudHits.value = []
  }
  if (bridge) {
    jobs.push(
      bridge
        .localSearch(term)
        .then((hits) => {
          if (seq === requestSeq) localHits.value = hits
        })
        .catch(() => {
          if (seq === requestSeq) {
            localHits.value = []
            localError.value = '本地索引不可用，请检查目录授权与可信来源'
          }
        }),
    )
  } else {
    localHits.value = []
  }
  await Promise.all(jobs)
  if (seq === requestSeq) searching.value = false
}

function scheduleSearch(): void {
  if (debounceTimer) window.clearTimeout(debounceTimer)
  const term = query.value.trim()
  if (!term) {
    requestSeq++
    cloudHits.value = []
    localHits.value = []
    searching.value = false
    activeIndex.value = 0
    return
  }
  searching.value = true
  debounceTimer = window.setTimeout(() => {
    void runSearch(term)
  }, 180)
}

watch(query, () => {
  activeIndex.value = 0
  scheduleSearch()
})
watch(cloudEnabled, () => {
  if (query.value.trim()) scheduleSearch()
})
watch(
  () => entries.value.length,
  (length) => {
    if (activeIndex.value >= length) activeIndex.value = Math.max(0, length - 1)
  },
)

function reset(): void {
  query.value = ''
  activeIndex.value = 0
  cloudHits.value = []
  localHits.value = []
  cloudError.value = ''
  localError.value = ''
  searching.value = false
  requestSeq++
}

async function openPalette(): Promise<void> {
  reset()
  await nextTick()
  inputRef.value?.focus()
}

function close(): void {
  uiStore.closeCommandPalette()
}

function executeSelected(): void {
  const entry = entries.value[activeIndex.value]
  if (!entry) return
  close()
  void entry.run()
}

function onKeydown(e: KeyboardEvent): void {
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

function globalKey(e: KeyboardEvent): void {
  if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
    e.preventDefault()
    if (uiStore.commandPaletteOpen) close()
    else uiStore.openCommandPalette()
  }
  if (e.key === 'Escape' && uiStore.commandPaletteOpen) close()
}

watch(
  () => uiStore.commandPaletteOpen,
  (open) => {
    if (!open) return
    void openPalette()
    if (getToken() && projectStore.loaded === false) projectStore.load().catch(() => {})
  },
)

onMounted(() => {
  document.addEventListener('keydown', globalKey)
})
onBeforeUnmount(() => {
  document.removeEventListener('keydown', globalKey)
  if (debounceTimer) window.clearTimeout(debounceTimer)
})
</script>

<template>
  <Teleport to="body">
    <Transition name="cmdk">
      <div
        v-if="uiStore.commandPaletteOpen"
        class="fixed inset-0 z-[160] flex items-start justify-center p-4 pt-[12vh]"
        @pointerdown.self="close"
      >
        <div class="absolute inset-0 bg-black/25" @click="close" />
        <section
          class="v2-palette relative w-full max-w-[640px] overflow-hidden rounded-[16px] border border-[var(--border)] bg-[var(--bg-surface)] shadow-[var(--shadow-pop)]"
          role="dialog"
          aria-modal="true"
          aria-label="全局搜索"
        >
          <div class="flex h-13 items-center gap-2.5 border-b border-[var(--border)] px-4">
            <Search :size="17" class="shrink-0 text-[var(--text-muted)]" />
            <input
              ref="inputRef"
              v-model="query"
              class="h-12 min-w-0 flex-1 bg-transparent text-[14.5px] text-[var(--text-strong)] outline-none placeholder:text-[var(--text-faint)]"
              placeholder="搜索问题、需求、任务、项目、资源或本机笔记…"
              role="combobox"
              aria-expanded="true"
              aria-controls="v2-palette-results"
              @keydown="onKeydown"
            />
            <span v-if="searching" class="text-[11px] text-[var(--text-faint)]">搜索中…</span>
            <kbd class="v2-palette-kbd">ESC</kbd>
          </div>

          <div id="v2-palette-results" class="max-h-[52vh] overflow-y-auto p-1.5" role="listbox">
            <p v-if="cloudError || localError" class="px-3 py-2 text-[12px] text-[var(--tag-orange-text)]">
              {{ [cloudError, localError].filter(Boolean).join('；') }}
            </p>
            <button
              v-for="(entry, i) in entries"
              :key="entry.id"
              class="v2-palette-row"
              :class="{ active: i === activeIndex }"
              role="option"
              :aria-selected="i === activeIndex"
              @mousemove="activeIndex = i"
              @click="executeSelected()"
            >
              <span class="v2-palette-icon">
                <component :is="entry.icon" :size="15" />
              </span>
              <span class="min-w-0 flex-1 text-left">
                <span class="block truncate text-[13px] font-semibold text-[var(--text-strong)]">
                  {{ entry.title }}
                </span>
                <span v-if="entry.excerpt" class="mt-0.5 block truncate text-[11.5px] text-[var(--text-muted)]">
                  {{ entry.excerpt }}
                </span>
              </span>
              <span class="shrink-0 text-right text-[11px] text-[var(--text-faint)]">{{ entry.subtitle }}</span>
            </button>
            <p v-if="query.trim() && entries.length <= 1 && !searching" class="py-9 text-center text-[13px] text-[var(--text-muted)]">
              没有匹配的记录
            </p>
            <p v-if="!query.trim()" class="px-3 pt-2 pb-1 text-[11px] text-[var(--text-faint)]">
              输入关键词后按回车直达记录；问题命中会打开只读详情。
            </p>
          </div>

          <div class="flex flex-wrap items-center gap-3 border-t border-[var(--border)] px-4 py-2.5 text-[11px] text-[var(--text-faint)]">
            <span>↑↓ 选择</span>
            <span>↵ 打开</span>
            <label v-if="bridge" class="ml-auto flex cursor-pointer items-center gap-1.5">
              <input v-model="cloudEnabled" type="checkbox" class="accent-[var(--accent)]" />
              搜索云端（发送关键词）
            </label>
            <span v-else class="ml-auto">云端记录 + 浏览器可用的搜索范围</span>
          </div>
        </section>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.v2-palette {
  animation: pop-in 180ms cubic-bezier(0.22, 1, 0.36, 1);
}
.v2-palette-kbd {
  display: inline-flex;
  align-items: center;
  height: 22px;
  padding: 0 6px;
  border: 1px solid var(--border);
  border-radius: 6px;
  background: var(--bg-subtle);
  color: var(--text-muted);
  font-family: var(--font-mono);
  font-size: 10px;
}
.v2-palette-row {
  display: flex;
  width: 100%;
  align-items: center;
  gap: 10px;
  min-height: 48px;
  padding: 7px 10px;
  border-radius: 9px;
  transition: background-color 100ms ease;
}
.v2-palette-row.active {
  background: var(--bg-selected);
}
.v2-palette-icon {
  display: grid;
  place-items: center;
  width: 28px;
  height: 28px;
  flex: 0 0 28px;
  border-radius: 8px;
  background: var(--bg-subtle);
  color: var(--text-muted);
}
.v2-palette-row.active .v2-palette-icon {
  background: var(--accent-soft);
  color: var(--accent);
}
.cmdk-enter-active,
.cmdk-leave-active {
  transition: opacity 160ms ease;
}
.cmdk-enter-from,
.cmdk-leave-to {
  opacity: 0;
}
</style>
