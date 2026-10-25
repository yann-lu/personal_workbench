<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import type { Component } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  Archive,
  CalendarDays,
  ChevronDown,
  PanelLeftClose,
  PanelLeftOpen,
  House,
  Inbox,
  ListChecks,
  MoreHorizontal,
  Plus,
  Sun,
  Moon,
  Pencil,
  Trash2,
  ArchiveRestore,
} from 'lucide-vue-next'
import { MODULE_DEFS, sortModules, type MenuModuleKey } from '@/shared/lib/menu'
import { useProjectStore } from '@/entities/project/store'
import { useInboxStore } from '@/entities/inbox/store'
import { useTodayStore } from '@/entities/today/store'
import { usePomodoroStore } from '@/stores/pomodoro'
import { useThemeStore } from '@/stores/theme'
import { useUiStore } from '@/stores/ui'
import { useToastStore } from '@/shared/ui/toast-store'
import Dropdown from '@/shared/ui/Dropdown.vue'
import type { DropdownItem } from '@/shared/ui/Dropdown.vue'
import Dialog from '@/shared/ui/Dialog.vue'
import Input from '@/shared/ui/Input.vue'
import Button from '@/shared/ui/Button.vue'
import type { Project } from '@/entities/project/types'
import type { TagColor } from '@/shared/types'

const props = defineProps<{ collapsed: boolean; mobile: boolean }>()

const projectStore = useProjectStore()
const inboxStore = useInboxStore()
const todayStore = useTodayStore()
const themeStore = useThemeStore()
const uiStore = useUiStore()
const pomodoroStore = usePomodoroStore()
const toastStore = useToastStore()
const route = useRoute()
const router = useRouter()

// ── 模块导航：定义与默认序在 shared/lib/menu（Sidebar 与设置页「侧栏菜单」共用单一来源），
// 支持用户自定义排序与隐藏（stores/ui 持久化 localStorage）；工作台由品牌位承接 ──
const activeModule = computed<MenuModuleKey | null>(() => {
  const path = route.path
  if (path.startsWith('/p/')) return 'tasks'
  if (path.startsWith('/today')) return 'tasks'
  if (path.startsWith('/inbox')) return 'tasks'
  if (path.startsWith('/journal')) return 'journal'
  if (path.startsWith('/habits')) return 'habits'
  if (path.startsWith('/problems')) return 'problems'
  if (path.startsWith('/jobs')) return 'jobs'
  if (path.startsWith('/pomodoro')) return 'pomodoro'
  if (path.startsWith('/wheel')) return 'wheel'
  if (path.startsWith('/settings')) return 'settings'
  return null
})

/** 收件箱行高亮：挂在任务子树内，路径以 /inbox 开头即命中 */
const inboxActive = computed(() => route.path.startsWith('/inbox'))

/** 今日行高亮：精确匹配 /today（无子路由） */
const todayActive = computed(() => route.path === '/today')

// 侧栏常驻：挂载时拉一次收件箱，徽章计数随 store 增删转实时变化；失败静默（徽章保持空）
onMounted(() => {
  inboxStore.fetch().catch(() => {})
  todayStore.fetch().catch(() => {})
})

function goInbox(): void {
  void router.push('/inbox')
}

function goToday(): void {
  void router.push('/today')
}

/** 任务入口目标：最近未归档项目 → 项目列表第一项；无项目时回工作台空态承接创建 */
const taskTargetId = computed<string | null>(() => {
  const recentId = uiStore.recent.find((id) => {
    const project = projectStore.getById(id)
    return project && !project.archived
  })
  return recentId ?? projectStore.active[0]?.id ?? null
})

/** 专注进行中（非 idle）时模块项显示脉动小绿点 */
const pomodoroActive = computed(() => pomodoroStore.phase !== 'idle')

function openTasks(): void {
  if (taskTargetId.value) {
    uiStore.pushRecent(taskTargetId.value)
    void router.push(`/p/${taskTargetId.value}`)
  } else {
    void router.push('/')
  }
}

function goHome(): void {
  void router.push('/')
}

// 进入任务模块时自动展开项目子树（手动折叠后切走再回来会重新展开）
watch(activeModule, (m) => {
  if (m === 'tasks') uiStore.setProjectsExpanded(true)
})

interface ModuleNavItem {
  key: string
  name: string
  icon: Component
  active: boolean
  action: () => void
}

/** 全量模块（按用户自定义序）；渲染用 visibleModules */
const moduleItems = computed<ModuleNavItem[]>(() =>
  sortModules(
    MODULE_DEFS.map((def) => ({
      key: def.key,
      name: def.name,
      icon: def.icon,
      active: activeModule.value === def.key,
      action:
        def.key === 'tasks'
          ? openTasks
          : () => {
              void router.push(`/${def.key}`)
            },
    })),
    uiStore.menuOrder,
  ),
)

/** 应用隐藏配置后的可见模块；设置兜底不可隐藏（localStorage 被改坏也不消失） */
function isModuleVisible(key: string): boolean {
  return key === 'settings' || !uiStore.menuHidden.includes(key)
}

const visibleModules = computed<ModuleNavItem[]>(() =>
  moduleItems.value.filter((i) => isModuleVisible(i.key)),
)

const mobileTabs = computed<ModuleNavItem[]>(() => [
  {
    key: 'home',
    name: '工作台',
    icon: House,
    active: route.path === '/',
    action: goHome,
  },
  ...visibleModules.value,
])

// ── 移动端底栏收纳：tab 共 8 个放不下，底栏固定 工作台/任务/复盘/专注 + 「更多」，其余进弹层（spec REQ-JOB-002）──
const MOBILE_DOCK_KEYS = new Set(['home', 'tasks', 'journal', 'pomodoro'])

const mobileDockTabs = computed<ModuleNavItem[]>(() =>
  mobileTabs.value.filter((i) => MOBILE_DOCK_KEYS.has(i.key)),
)

const mobileMoreTabs = computed<ModuleNavItem[]>(() =>
  mobileTabs.value.filter((i) => !MOBILE_DOCK_KEYS.has(i.key)),
)

const moreOpen = ref(false)

function toggleMore(): void {
  moreOpen.value = !moreOpen.value
}

/** 弹层行点击：跳转并关闭 */
function openMoreTab(item: ModuleNavItem): void {
  moreOpen.value = false
  item.action()
}

function onMoreKey(e: KeyboardEvent): void {
  if (e.key === 'Escape') moreOpen.value = false
}

// Esc 关闭（与 Dialog 同模式）；路由变化时兜底关闭
watch(moreOpen, (open) => {
  if (open) document.addEventListener('keydown', onMoreKey)
  else document.removeEventListener('keydown', onMoreKey)
})
watch(
  () => route.path,
  () => {
    moreOpen.value = false
  },
)
onBeforeUnmount(() => document.removeEventListener('keydown', onMoreKey))

// ── 项目管理：展开子树里的新建 / 重命名 / 归档 / 删除 ─────────
const showArchived = ref(false)
const menuOpenId = ref<string | null>(null)
const createOpen = ref(false)
const renameTarget = ref<Project | null>(null)
const deleteTarget = ref<Project | null>(null)
const newName = ref('')
const renameValue = ref('')

const menuItems: DropdownItem[] = [
  { key: 'rename', label: '重命名', icon: Pencil },
  { key: 'archive', label: '归档', icon: Archive },
  { key: 'restore', label: '取消归档', icon: ArchiveRestore },
  { key: 'delete', label: '删除', icon: Trash2, danger: true, divider: true },
]

function currentProjectId(): string | null {
  return typeof route.params.projectId === 'string' ? route.params.projectId : null
}

function openProject(project: Project) {
  uiStore.pushRecent(project.id)
  void router.push(`/p/${project.id}`)
}

async function onMenuSelect(key: string, project: Project) {
  if (key === 'rename') {
    renameTarget.value = project
    renameValue.value = project.name
  } else if (key === 'archive') {
    await projectStore.toggleArchived(project.id)
    toastStore.success('项目已归档')
  } else if (key === 'restore') {
    await projectStore.toggleArchived(project.id)
  } else if (key === 'delete') {
    deleteTarget.value = project
  }
}

async function confirmCreate() {
  if (!newName.value.trim()) return
  const project = await projectStore.create({ name: newName.value.trim() })
  createOpen.value = false
  newName.value = ''
  openProject(project)
}

async function confirmRename() {
  if (renameTarget.value && renameValue.value.trim()) {
    await projectStore.update(renameTarget.value.id, { name: renameValue.value.trim() })
  }
  renameTarget.value = null
}

async function confirmDelete() {
  if (!deleteTarget.value) return
  const id = deleteTarget.value.id
  await projectStore.remove(id)
  if (currentProjectId() === id) void router.push('/')
  deleteTarget.value = null
}

function visibleItemsFor(project: Project): DropdownItem[] {
  return menuItems.filter((i) => (project.archived ? i.key !== 'archive' : i.key !== 'restore'))
}

const projectColors: TagColor[] = ['gray', 'red', 'orange', 'amber', 'green', 'teal', 'blue', 'purple']

function projectSwatch(project: Project): string {
  if (project.color) return `var(--tag-${project.color}-dot)`
  return `var(--tag-${projectColors[Number(project.id) % projectColors.length]}-dot)`
}

const tasksActive = computed(() => activeModule.value === 'tasks')
/** 任务模块高亮策略：子树展开时高亮交给具体项目；折叠侧栏或收起子树时高亮模块本身 */
const tasksRowActive = computed(
  () => tasksActive.value && (props.collapsed || !uiStore.projectsExpanded || !taskTargetId.value),
)
</script>

<template>
  <aside
    v-if="!mobile"
    class="relative z-20 flex shrink-0 flex-col border-r border-[var(--border)] transition-[width] duration-[var(--dur-view)] ease-[var(--ease-view)]"
    :style="{ width: collapsed ? '56px' : `${uiStore.sidebarWidth}px`, background: 'var(--bg-sidebar)' }"
  >
    <!-- 品牌位：点击回工作台 -->
    <div class="flex h-14 shrink-0 items-center px-3" :class="collapsed ? 'justify-center px-0' : ''">
      <button
        class="group flex items-center gap-2.5 rounded-[8px] py-1 text-left"
        :class="collapsed ? 'px-0' : 'pr-2 pl-1'"
        title="工作台"
        @click="goHome"
      >
        <span
          class="flex h-8 w-8 shrink-0 items-center justify-center rounded-[9px] bg-[var(--accent)] text-[var(--accent-contrast)] shadow-[var(--shadow-soft)] transition-transform duration-[var(--dur-micro)] ease-[var(--ease-spring)] group-hover:scale-105"
        >
          <svg width="16" height="16" viewBox="0 0 16 16" fill="none">
            <rect x="1.5" y="1.5" width="5.5" height="5.5" rx="1.8" fill="currentColor" opacity="0.55" />
            <rect x="9" y="1.5" width="5.5" height="5.5" rx="1.8" fill="currentColor" opacity="0.95" />
            <rect x="1.5" y="9" width="5.5" height="5.5" rx="1.8" fill="currentColor" opacity="0.95" />
            <rect x="9" y="9" width="5.5" height="5.5" rx="1.8" fill="currentColor" opacity="0.55" />
          </svg>
        </span>
        <span
          v-if="!collapsed"
          class="text-[14px] font-bold tracking-tight text-[var(--text-strong)] transition-colors group-hover:text-[var(--accent)]"
        >Workbench</span>
      </button>
    </div>

    <div class="flex min-h-0 flex-1 flex-col overflow-y-auto px-2.5 pb-2" :class="collapsed ? 'items-center' : ''">
      <!-- 任务模块：父级行 + 可折叠项目子树（tasks 模块可被用户隐藏，设置里找回） -->
      <div v-if="isModuleVisible('tasks')" class="w-full">
        <div
          class="group flex h-9 w-full items-center rounded-[8px] pr-1 transition-all duration-[var(--dur-micro)] ease-[var(--ease-micro)]"
          :class="tasksRowActive ? 'bg-[var(--bg-selected)]' : 'hover:bg-[var(--bg-hover)]'"
        >
          <button
            class="flex h-full min-w-0 flex-1 items-center gap-2.5 rounded-[8px] px-2 text-left"
            :title="collapsed ? '任务' : undefined"
            @click="openTasks"
          >
            <ListChecks
              :size="16"
              class="shrink-0"
              :class="tasksActive ? 'text-[var(--accent)]' : 'text-[var(--text-muted)]'"
            />
            <span
              v-if="!collapsed"
              class="flex-1 truncate text-[13px]"
              :class="tasksRowActive ? 'font-semibold text-[var(--text-strong)]' : 'text-[var(--text)]'"
            >任务</span>
          </button>
          <button
            v-if="!collapsed"
            class="flex h-5 w-5 shrink-0 items-center justify-center rounded-[6px] text-[var(--text-faint)] hover:bg-[var(--bg-subtle)] hover:text-[var(--text)]"
            :aria-label="uiStore.projectsExpanded ? '收起项目' : '展开项目'"
            @click.stop="uiStore.setProjectsExpanded(!uiStore.projectsExpanded)"
          >
            <ChevronDown
              :size="13"
              class="transition-transform duration-[var(--dur-micro)] ease-[var(--ease-micro)]"
              :class="uiStore.projectsExpanded ? '' : '-rotate-90'"
            />
          </button>
        </div>

        <!-- 项目子树：任务模块的子实体，不再与模块平级 -->
        <div v-if="!collapsed && uiStore.projectsExpanded" class="mb-1.5 mt-1">
          <!-- 今日行：跨项目聚合逾期 + 今日到期任务 -->
          <button
            class="flex h-8 w-full items-center gap-2 rounded-[8px] pl-[34px] pr-2 text-[13px] transition-all duration-[var(--dur-micro)]"
            :class="
              todayActive
                ? 'bg-[var(--bg-selected)] font-semibold text-[var(--text-strong)]'
                : 'text-[var(--text)] hover:bg-[var(--bg-hover)]'
            "
            @click="goToday"
          >
            <CalendarDays
              :size="14"
              class="shrink-0"
              :class="todayActive ? 'text-[var(--accent)]' : 'text-[var(--text-muted)]'"
            />
            <span class="flex-1 truncate text-left">今日</span>
            <span
              v-if="todayStore.count > 0"
              class="shrink-0 rounded-full bg-[var(--bg-selected)] px-1.5 text-[11px] font-semibold leading-[18px] tabular-nums text-[var(--accent)]"
            >{{ todayStore.count }}</span>
          </button>

          <!-- 收件箱行：随手捕获的未处理条目，徽章数来自 inbox store -->
          <button
            class="flex h-8 w-full items-center gap-2 rounded-[8px] pl-[34px] pr-2 text-[13px] transition-all duration-[var(--dur-micro)]"
            :class="
              inboxActive
                ? 'bg-[var(--bg-selected)] font-semibold text-[var(--text-strong)]'
                : 'text-[var(--text)] hover:bg-[var(--bg-hover)]'
            "
            @click="goInbox"
          >
            <Inbox
              :size="14"
              class="shrink-0"
              :class="inboxActive ? 'text-[var(--accent)]' : 'text-[var(--text-muted)]'"
            />
            <span class="flex-1 truncate text-left">收件箱</span>
            <span
              v-if="inboxStore.count > 0"
              class="shrink-0 rounded-full bg-[var(--bg-selected)] px-1.5 text-[11px] font-semibold leading-[18px] tabular-nums text-[var(--accent)]"
            >{{ inboxStore.count }}</span>
          </button>

          <div class="flex h-8 items-center justify-between pl-[34px] pr-1.5">
            <span class="text-[11px] font-bold tracking-[0.04em] text-[var(--text-faint)]">项目</span>
            <button
              class="rounded-[6px] p-1 text-[var(--text-muted)] hover:bg-[var(--bg-hover)] hover:text-[var(--text)]"
              aria-label="新建项目"
              @click="createOpen = true"
            >
              <Plus :size="13" />
            </button>
          </div>

          <div v-if="projectStore.active.length === 0" class="flex h-8 items-center pl-[34px] text-[12.5px] text-[var(--text-faint)]">
            暂无项目
          </div>

          <div v-for="project in projectStore.active" :key="project.id" class="group relative my-px flex items-center">
            <button
              class="flex h-8 min-w-0 flex-1 items-center gap-2 rounded-[8px] pl-[34px] pr-2 text-[13px] transition-all duration-[var(--dur-micro)]"
              :class="
                currentProjectId() === project.id
                  ? 'bg-[var(--bg-selected)] font-semibold text-[var(--text-strong)]'
                  : 'text-[var(--text)] hover:bg-[var(--bg-hover)]'
              "
              @click="openProject(project)"
            >
              <span
                class="h-[7px] w-[7px] shrink-0 rounded-full transition-transform duration-[var(--dur-micro)] ease-[var(--ease-spring)]"
                :class="currentProjectId() === project.id ? 'scale-125' : ''"
                :style="{ background: projectSwatch(project) }"
              />
              <span class="truncate flex-1 text-left">{{ project.name }}</span>
            </button>
            <Dropdown
              :open="menuOpenId === project.id"
              placement="right-start"
              :items="visibleItemsFor(project)"
              @close="menuOpenId = null"
              @select="(key: string) => onMenuSelect(key, project)"
            >
              <template #trigger>
                <button
                  class="absolute right-1 top-1/2 -translate-y-1/2 rounded-[6px] p-1 text-[var(--text-muted)] opacity-0 transition-opacity hover:bg-[var(--bg-subtle)] hover:text-[var(--text)] group-hover:opacity-100"
                  aria-label="项目操作"
                  @click.stop="menuOpenId = project.id"
                >
                  <MoreHorizontal :size="13" />
                </button>
              </template>
            </Dropdown>
          </div>

          <button
            v-if="projectStore.archived.length > 0"
            class="mt-0.5 flex h-8 items-center gap-1.5 rounded-[8px] pl-[34px] pr-2 text-[12.5px] text-[var(--text-faint)] transition-colors hover:bg-[var(--bg-hover)] hover:text-[var(--text-muted)]"
            @click="showArchived = !showArchived"
          >
            <Archive :size="12" />
            归档（{{ projectStore.archived.length }}）
          </button>
          <div v-if="showArchived && projectStore.archived.length > 0">
            <button
              v-for="project in projectStore.archived"
              :key="project.id"
              class="flex h-8 w-full items-center gap-2 rounded-[8px] pl-[34px] pr-2 text-[13px] text-[var(--text-muted)] transition-colors hover:bg-[var(--bg-hover)]"
              @click="openProject(project)"
            >
              <span class="h-[7px] w-[7px] shrink-0 rounded-full opacity-60" :style="{ background: projectSwatch(project) }" />
              <span class="truncate flex-1 text-left">{{ project.name }}</span>
            </button>
          </div>
        </div>
      </div>

      <!-- 其余模块 -->
      <button
        v-for="item in visibleModules.filter((i) => i.key !== 'tasks')"
        :key="item.key"
        :title="collapsed ? item.name : undefined"
        class="flex h-9 w-full items-center gap-2.5 rounded-[8px] px-2 text-[13px] transition-all duration-[var(--dur-micro)] ease-[var(--ease-micro)]"
        :class="
          item.active
            ? 'bg-[var(--bg-selected)] font-semibold text-[var(--text-strong)]'
            : 'text-[var(--text)] hover:bg-[var(--bg-hover)]'
        "
        @click="item.action()"
      >
        <span class="relative shrink-0">
          <component :is="item.icon" :size="16" :class="item.active ? 'text-[var(--accent)]' : 'text-[var(--text-muted)]'" />
          <span
            v-if="item.key === 'pomodoro' && pomodoroActive"
            class="absolute -right-1 -top-1 flex h-1.5 w-1.5"
          >
            <span class="absolute inline-flex h-full w-full animate-ping rounded-full bg-[var(--success)] opacity-60"></span>
            <span class="relative inline-flex h-1.5 w-1.5 rounded-full bg-[var(--success)]"></span>
          </span>
        </span>
        <span v-if="!collapsed" class="flex-1 truncate text-left">{{ item.name }}</span>
      </button>
    </div>

    <div class="border-t border-[var(--border)] p-2.5" :class="collapsed ? 'flex flex-col items-center gap-1' : 'flex items-center justify-between'">
      <button
        class="rounded-[8px] p-1.5 text-[var(--text-muted)] hover:bg-[var(--bg-hover)] hover:text-[var(--text)] transition-colors"
        :title="themeStore.mode === 'light' ? '切换深色' : '切换浅色'"
        @click="themeStore.toggle()"
      >
        <Transition name="crossfade" mode="out-in">
          <Moon v-if="themeStore.mode === 'light'" key="moon" :size="16" />
          <Sun v-else key="sun" :size="16" />
        </Transition>
      </button>
      <button
        class="rounded-[8px] p-1.5 text-[var(--text-muted)] hover:bg-[var(--bg-hover)] hover:text-[var(--text)] transition-colors"
        :title="collapsed ? '展开侧栏' : '收起侧栏'"
        @click="uiStore.toggleSidebar()"
      >
        <PanelLeftClose v-if="!collapsed" :size="16" />
        <PanelLeftOpen v-else :size="16" />
      </button>
    </div>
  </aside>

  <!-- mobile bottom tab bar：工作台 / 任务 / 复盘 / 专注 + 更多（习惯/刷题/求职/设置收进「更多」弹层；主题切换保留在头像菜单） -->
  <template v-else>
    <nav
      class="fixed inset-x-0 bottom-0 z-30 flex h-[calc(58px+env(safe-area-inset-bottom))] items-center justify-around border-t border-[var(--border)] bg-[var(--bg-surface)]/95 px-2 pb-[env(safe-area-inset-bottom)] backdrop-blur-lg"
    >
      <button
        v-for="item in mobileDockTabs"
        :key="item.key"
        class="flex flex-col items-center gap-0.5 rounded-full px-3.5 py-1.5 text-[11px] transition-colors duration-[var(--dur-micro)]"
        :class="item.active ? 'bg-[var(--bg-selected)] font-semibold text-[var(--accent)]' : 'text-[var(--text-muted)]'"
        @click="item.action()"
      >
        <span class="relative">
          <component :is="item.icon" :size="19" />
          <span
            v-if="item.key === 'pomodoro' && pomodoroActive"
            class="absolute -right-1.5 -top-0.5 flex h-1.5 w-1.5"
          >
            <span class="absolute inline-flex h-full w-full animate-ping rounded-full bg-[var(--success)] opacity-60"></span>
            <span class="relative inline-flex h-1.5 w-1.5 rounded-full bg-[var(--success)]"></span>
          </span>
        </span>
        {{ item.name }}
      </button>
      <button
        class="flex flex-col items-center gap-0.5 rounded-full px-3.5 py-1.5 text-[11px] transition-colors duration-[var(--dur-micro)]"
        :class="moreOpen ? 'bg-[var(--bg-selected)] font-semibold text-[var(--accent)]' : 'text-[var(--text-muted)]'"
        @click="toggleMore"
      >
        <MoreHorizontal :size="19" />
        更多
      </button>
    </nav>

    <!-- 「更多」弹层：fixed 底部面板，入场复用全局 fade-up keyframes（anim-view） -->
    <Transition name="more-sheet">
      <div v-if="moreOpen" class="fixed inset-0 z-40">
        <div class="absolute inset-0 bg-black/30" @click="moreOpen = false" />
        <div
          class="anim-view absolute inset-x-0 bottom-[calc(58px+env(safe-area-inset-bottom))] rounded-t-[16px] border-t border-[var(--border)] bg-[var(--bg-surface)] p-2 shadow-[var(--shadow-pop)]"
        >
          <button
            v-for="item in mobileMoreTabs"
            :key="item.key"
            class="flex h-11 w-full items-center gap-3 rounded-[8px] px-4 text-left text-[13.5px] transition-colors duration-[var(--dur-micro)]"
            :class="item.active ? 'font-semibold text-[var(--accent)]' : 'text-[var(--text)] hover:bg-[var(--bg-hover)]'"
            @click="openMoreTab(item)"
          >
            <component :is="item.icon" :size="17" :class="item.active ? 'text-[var(--accent)]' : 'text-[var(--text-muted)]'" />
            {{ item.name }}
          </button>
        </div>
      </div>
    </Transition>
  </template>

  <Dialog :open="createOpen" title="新建项目" @close="createOpen = false">
    <Input v-model="newName" placeholder="项目名称，如 2026 Q4" @keydown.enter="confirmCreate" />
    <template #footer>
      <Button @click="createOpen = false">取消</Button>
      <Button variant="primary" @click="confirmCreate">创建</Button>
    </template>
  </Dialog>

  <Dialog :open="renameTarget !== null" title="重命名项目" @close="renameTarget = null">
    <Input v-model="renameValue" @keydown.enter="confirmRename" />
    <template #footer>
      <Button @click="renameTarget = null">取消</Button>
      <Button variant="primary" @click="confirmRename">保存</Button>
    </template>
  </Dialog>

  <Dialog :open="deleteTarget !== null" title="删除项目" @close="deleteTarget = null">
    <p class="text-[13px] text-[var(--text-muted)]">
      确定删除「{{ deleteTarget?.name }}」？其中的任务与记录都会被删除，此操作不可撤销。
    </p>
    <template #footer>
      <Button @click="deleteTarget = null">取消</Button>
      <Button variant="danger" @click="confirmDelete">删除</Button>
    </template>
  </Dialog>
</template>

<style scoped>
.crossfade-enter-active,
.crossfade-leave-active {
  transition: opacity 160ms ease;
}
.crossfade-enter-from,
.crossfade-leave-to {
  opacity: 0;
}

/* 「更多」弹层离场整体淡出；入场由面板上的 anim-view（fade-up）承担 */
.more-sheet-leave-active {
  transition: opacity 140ms ease;
}
.more-sheet-leave-to {
  opacity: 0;
}
</style>
