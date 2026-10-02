<script setup lang="ts">
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  Archive,
  ChevronsLeft,
  ChevronsRight,
  MoreHorizontal,
  PanelBottom,
  Plus,
  Sun,
  Moon,
  Pencil,
  Trash2,
  ArchiveRestore,
} from 'lucide-vue-next'
import { useProjectStore } from '@/entities/project/store'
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

defineProps<{ collapsed: boolean; mobile: boolean }>()

const projectStore = useProjectStore()
const themeStore = useThemeStore()
const uiStore = useUiStore()
const toastStore = useToastStore()
const route = useRoute()
const router = useRouter()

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
  router.push(`/p/${project.id}`)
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
  router.push(`/p/${project.id}`)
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
  if (currentProjectId() === id) router.push('/')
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
</script>

<template>
  <aside
    v-if="!mobile"
    class="relative z-20 flex shrink-0 flex-col border-r border-[var(--border)] bg-[var(--bg-surface)] transition-[width] duration-[var(--dur-view)] ease-[var(--ease-view)]"
    :style="{ width: collapsed ? '52px' : `${uiStore.sidebarWidth}px` }"
  >
    <div class="flex min-h-0 flex-1 flex-col overflow-y-auto px-2 py-3" :class="collapsed ? 'items-center' : ''">
      <template v-if="!collapsed">
        <div class="mb-1 flex items-center justify-between px-1.5">
          <span class="text-[11.5px] font-medium uppercase tracking-wider text-[var(--text-muted)]">项目</span>
          <button
            class="rounded-[6px] p-1 text-[var(--text-muted)] hover:bg-[var(--bg-hover)] hover:text-[var(--text)]"
            @click="createOpen = true"
          >
            <Plus :size="14" />
          </button>
        </div>
      </template>
      <button
        v-else
        class="mb-2 rounded-[8px] p-1.5 text-[var(--text-muted)] hover:bg-[var(--bg-hover)] hover:text-[var(--text)]"
        @click="createOpen = true"
      >
        <Plus :size="16" />
      </button>

      <div
        v-for="project in projectStore.active"
        :key="project.id"
        class="group relative my-0.5"
      >
        <button
          class="flex h-8 w-full items-center gap-2 rounded-[8px] px-2 text-[13px] transition-colors duration-[var(--dur-micro)]"
          :class="[
            currentProjectId() === project.id
              ? 'bg-[var(--bg-selected)] text-[var(--text-strong)] font-medium'
              : 'text-[var(--text)] hover:bg-[var(--bg-hover)]',
          ]"
          @click="openProject(project)"
        >
          <span class="h-2 w-2 shrink-0 rounded-full" :style="{ background: projectSwatch(project) }" />
          <span v-if="!collapsed" class="truncate flex-1 text-left">{{ project.name }}</span>
        </button>
        <span
          v-if="currentProjectId() === project.id"
          class="absolute left-[-8px] top-1/2 h-4 w-[3px] -translate-y-1/2 rounded-full bg-[var(--accent)]"
        />
        <Dropdown
          v-if="!collapsed"
          :open="menuOpenId === project.id"
          placement="right-start"
          :items="visibleItemsFor(project)"
          @close="menuOpenId = null"
          @select="(key: string) => onMenuSelect(key, project)"
        >
          <template #trigger>
            <button
              class="absolute right-1 top-1/2 -translate-y-1/2 rounded-[5px] p-1 text-[var(--text-muted)] opacity-0 transition-opacity hover:bg-[var(--bg-subtle)] hover:text-[var(--text)] group-hover:opacity-100"
              @click.stop="menuOpenId = project.id"
            >
              <MoreHorizontal :size="14" />
            </button>
          </template>
        </Dropdown>
      </div>

      <template v-if="!collapsed">
        <button
          class="mt-2 flex items-center gap-2 rounded-[8px] px-2 py-1.5 text-[12.5px] text-[var(--text-muted)] hover:bg-[var(--bg-hover)]"
          @click="showArchived = !showArchived"
        >
          <Archive :size="14" />
          归档区（{{ projectStore.archived.length }}）
        </button>
        <div v-if="showArchived">
          <button
            v-for="project in projectStore.archived"
            :key="project.id"
            class="group relative flex h-8 w-full items-center gap-2 rounded-[8px] px-2 text-[13px] text-[var(--text-muted)] hover:bg-[var(--bg-hover)]"
            @click="openProject(project)"
          >
            <span class="h-2 w-2 rounded-full" :style="{ background: projectSwatch(project) }" />
            <span class="truncate flex-1 text-left">{{ project.name }}</span>
          </button>
        </div>
      </template>
    </div>

    <div class="border-t border-[var(--border)] p-2" :class="collapsed ? 'flex flex-col items-center gap-1' : 'flex items-center justify-between'">
      <button
        class="rounded-[8px] p-1.5 text-[var(--text-muted)] hover:bg-[var(--bg-hover)] hover:text-[var(--text)] transition-colors"
        @click="themeStore.toggle()"
      >
        <Transition name="crossfade" mode="out-in">
          <Moon v-if="themeStore.mode === 'light'" key="moon" :size="16" />
          <Sun v-else key="sun" :size="16" />
        </Transition>
      </button>
      <button
        class="rounded-[8px] p-1.5 text-[var(--text-muted)] hover:bg-[var(--bg-hover)] hover:text-[var(--text)] transition-colors"
        @click="uiStore.toggleSidebar()"
      >
        <ChevronsRight v-if="!collapsed" :size="16" />
        <ChevronsLeft v-else :size="16" />
      </button>
    </div>
  </aside>

  <!-- mobile bottom tab bar -->
  <nav
    v-else
    class="fixed inset-x-0 bottom-0 z-30 flex items-center justify-around border-t border-[var(--border)] bg-[var(--bg-surface)] px-2 py-1.5 pb-[max(0.375rem,env(safe-area-inset-bottom))]"
  >
    <RouterLink to="/" class="flex flex-col items-center gap-0.5 rounded-[8px] px-3 py-1 text-[11px] text-[var(--text-muted)]">
      <PanelBottom :size="18" />
      首页
    </RouterLink>
    <button
      v-for="project in projectStore.active.slice(0, 3)"
      :key="project.id"
      class="flex max-w-[72px] flex-col items-center gap-0.5 rounded-[8px] px-2 py-1 text-[11px]"
      :class="currentProjectId() === project.id ? 'text-[var(--accent)]' : 'text-[var(--text-muted)]'"
      @click="openProject(project)"
    >
      <span class="h-2 w-2 rounded-full" :style="{ background: projectSwatch(project) }" />
      <span class="truncate w-full text-center">{{ project.name }}</span>
    </button>
    <button class="flex flex-col items-center gap-0.5 rounded-[8px] px-3 py-1 text-[11px] text-[var(--text-muted)]" @click="themeStore.toggle()">
      <Moon v-if="themeStore.mode === 'light'" :size="18" />
      <Sun v-else :size="18" />
      主题
    </button>
  </nav>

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
    <p class="text-[13.5px] text-[var(--text-muted)]">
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
</style>
