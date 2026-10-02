<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  ArrowDownWideNarrow,
  Copy,
  Eye,
  Filter,
  LayoutGrid,
  ListFilter,
  Pencil,
  Plus,
  Rows3,
  Trash2,
  X,
} from 'lucide-vue-next'
import type { Field, FilterOp, View, ViewConfig } from '@/shared/types'
import { useViewStore } from '@/entities/view/store'
import { useToastStore } from '@/shared/ui/toast-store'
import { cloneConfig, defaultViewConfig } from '@/shared/lib/view-config'
import Dropdown from '@/shared/ui/Dropdown.vue'
import Popover from '@/shared/ui/Popover.vue'
import Dialog from '@/shared/ui/Dialog.vue'
import Input from '@/shared/ui/Input.vue'
import Button from '@/shared/ui/Button.vue'
import SortPanel from './SortPanel.vue'
import FilterPanel from './FilterPanel.vue'
import GroupPanel from './GroupPanel.vue'
import FieldsPanel from './FieldsPanel.vue'

const props = defineProps<{
  projectId: string
  fields: Field[]
  view: View
}>()

const router = useRouter()
const viewStore = useViewStore()
const toastStore = useToastStore()

const tabs = viewStore.views(props.projectId)

const tabMenuId = ref<string | null>(null)
const renameOpen = ref(false)
const renameValue = ref('')
const createOpen = ref(false)
const newViewName = ref('')
const newViewType = ref<'table' | 'board'>('table')

type PanelKind = 'sort' | 'filter' | 'group' | 'fields' | null
const panel = ref<PanelKind>(null)

function config(): ViewConfig {
  return cloneConfig(props.view.config)
}
async function persist(next: ViewConfig) {
  try {
    await viewStore.saveConfig(props.view.id, next)
  } catch {
    toastStore.error('配置保存失败')
  }
}

function openTab(id: string) {
  router.push(`/p/${props.projectId}/v/${id}`)
}

async function onTabMenu(key: string) {
  const id = tabMenuId.value
  tabMenuId.value = null
  if (!id) return
  if (key === 'rename') {
    const view = viewStore.getView(id)
    renameValue.value = view?.name ?? ''
    renameOpen.value = true
  } else if (key === 'duplicate') {
    const view = viewStore.getView(id)
    if (view) {
      const copy = await viewStore.duplicate(view)
      toastStore.success('视图已复制')
      openTab(copy.id)
    }
  } else if (key === 'delete') {
    if (viewStore.views(props.projectId).length <= 1) {
      toastStore.error('至少保留一个视图')
      return
    }
    await viewStore.remove(id)
    toastStore.success('视图已删除')
    if (id === props.view.id) {
      const next = viewStore.views(props.projectId)[0]
      router.replace(next ? `/p/${props.projectId}/v/${next.id}` : '/')
    }
  }
}

async function confirmRename() {
  if (tabMenuId.value || renameOpen.value) {
    const view = viewStore.getView(props.view.id)
    void view
  }
  renameOpen.value = false
}

async function confirmCreate() {
  if (!newViewName.value.trim()) return
  const base = config()
  void defaultViewConfig
  const created = await viewStore.create(props.projectId, {
    name: newViewName.value.trim(),
    type: newViewType.value,
    config: newViewType.value === props.view.type ? base : undefined,
  })
  createOpen.value = false
  newViewName.value = ''
  openTab(created.id)
}

const densities: { key: ViewConfig['density']; label: string }[] = [
  { key: 'compact', label: '紧凑 40' },
  { key: 'comfortable', label: '舒适 48' },
  { key: 'cozy', label: '宽松 60' },
]
const densityOpen = ref(false)
async function setDensity(key: ViewConfig['density']) {
  densityOpen.value = false
  const next = config()
  next.density = key
  await persist(next)
}

const filterCount = props.view.config.filters.conditions.length
const sortCount = props.view.config.sorts.length
</script>

<template>
  <div class="flex shrink-0 items-center gap-1.5 border-b border-[var(--border)] pl-2 pr-3 h-[46px] overflow-x-auto" :style="{ background: 'var(--bg-toolbar)' }">
    <!-- view tabs -->
    <div class="flex items-center gap-0.5">
      <button
        v-for="tab in tabs"
        :key="tab.id"
        class="group relative flex h-7 items-center gap-1.5 rounded-[8px] px-2.5 text-[13px] transition-colors"
        :class="tab.id === view.id ? 'bg-[var(--bg-selected)] text-[var(--text-strong)] font-medium' : 'text-[var(--text-muted)] hover:bg-[var(--bg-hover)] hover:text-[var(--text)]'"
        @click="openTab(tab.id)"
      >
        <LayoutGrid v-if="tab.type === 'board'" :size="13" />
        <Rows3 v-else :size="13" />
        {{ tab.name }}
        <Dropdown
          :open="tabMenuId === tab.id"
          placement="bottom-start"
          :width="172"
          @close="tabMenuId = null"
          @select="onTabMenu"
        >
          <template #trigger>
            <span
              class="rounded-[4px] p-0.5 opacity-0 group-hover:opacity-100 hover:bg-[var(--bg-subtle)]"
              @click.stop="tabMenuId = tab.id"
            >
              <svg width="12" height="12" viewBox="0 0 12 12"><circle cx="6" cy="2.4" r="1.2" fill="currentColor"/><circle cx="6" cy="6" r="1.2" fill="currentColor"/><circle cx="6" cy="9.6" r="1.2" fill="currentColor"/></svg>
            </span>
          </template>
          <div>
            <button class="flex w-full items-center gap-2 rounded-[8px] px-2.5 h-8 text-[13px] hover:bg-[var(--bg-hover)]" @click="tabMenuId=null; renameValue=view.name; renameOpen=true">
              <Pencil :size="14" />重命名
            </button>
            <button class="flex w-full items-center gap-2 rounded-[8px] px-2.5 h-8 text-[13px] hover:bg-[var(--bg-hover)]" @click="onTabMenu('duplicate')">
              <Copy :size="14" />复制视图
            </button>
            <div class="my-1 h-px bg-[var(--border)] mx-1" />
            <button class="flex w-full items-center gap-2 rounded-[8px] px-2.5 h-8 text-[13px] text-[var(--danger)] hover:bg-[var(--danger)]/10" @click="onTabMenu('delete')">
              <Trash2 :size="14" />删除视图
            </button>
          </div>
        </Dropdown>
      </button>
      <button
        class="flex h-7 w-7 items-center justify-center rounded-[8px] text-[var(--text-muted)] hover:bg-[var(--bg-hover)] hover:text-[var(--text)]"
        @click="createOpen = true"
      >
        <Plus :size="15" />
      </button>
    </div>

    <div class="mx-2 h-5 w-px bg-[var(--border)]" />

    <!-- config buttons (table only meaningful) -->
    <template v-if="view.type === 'table'">
      <Popover :open="panel === 'group'" width="280" @close="panel = null">
        <template #trigger>
          <button
            class="flex h-8 items-center gap-1.5 rounded-[9px] border px-3 text-[12.5px] transition-all duration-[var(--dur-micro)]"
            :class="view.config.groupBy
              ? 'border-[var(--accent)] bg-[var(--accent)] text-white shadow-[0_2px_8px_rgba(79,70,229,0.3)]'
              : 'border-[var(--control-border)] bg-[var(--bg-surface)] text-[var(--text)] hover:border-[var(--accent)] hover:bg-[var(--accent-soft)]'"
            @click="panel = panel === 'group' ? null : 'group'"
          >
            <ListFilter :size="13" />
            分组
          </button>
        </template>
        <GroupPanel :fields="fields" :view="view" @apply="persist" />
      </Popover>

      <Popover :open="panel === 'sort'" width="320" @close="panel = null">
        <template #trigger>
          <button
            class="flex h-8 items-center gap-1.5 rounded-[9px] border px-3 text-[12.5px] transition-all duration-[var(--dur-micro)]"
            :class="sortCount
              ? 'border-[var(--accent)] bg-[var(--accent)] text-white shadow-[0_2px_8px_rgba(79,70,229,0.3)]'
              : 'border-[var(--control-border)] bg-[var(--bg-surface)] text-[var(--text)] hover:border-[var(--accent)] hover:bg-[var(--accent-soft)]'"
            @click="panel = panel === 'sort' ? null : 'sort'"
          >
            <ArrowDownWideNarrow :size="13" />
            排序
            <span v-if="sortCount" class="tnum flex h-4 min-w-4 items-center justify-center rounded-full bg-white/25 px-1 text-[11px]">{{ sortCount }}</span>
          </button>
        </template>
        <SortPanel :fields="fields" :view="view" @apply="persist" />
      </Popover>

      <Popover :open="panel === 'filter'" width="360" @close="panel = null">
        <template #trigger>
          <button
            class="flex h-8 items-center gap-1.5 rounded-[9px] border px-3 text-[12.5px] transition-all duration-[var(--dur-micro)]"
            :class="filterCount
              ? 'border-[var(--accent)] bg-[var(--accent)] text-white shadow-[0_2px_8px_rgba(79,70,229,0.3)]'
              : 'border-[var(--control-border)] bg-[var(--bg-surface)] text-[var(--text)] hover:border-[var(--accent)] hover:bg-[var(--accent-soft)]'"
            @click="panel = panel === 'filter' ? null : 'filter'"
          >
            <Filter :size="13" />
            筛选
            <span v-if="filterCount" class="tnum flex h-4 min-w-4 items-center justify-center rounded-full bg-white/25 px-1 text-[11px]">{{ filterCount }}</span>
          </button>
        </template>
        <FilterPanel :fields="fields" :view="view" @apply="persist" />
      </Popover>

      <Popover :open="panel === 'fields'" width="280" @close="panel = null">
        <template #trigger>
          <button
            class="flex h-8 items-center gap-1.5 rounded-[9px] border border-[var(--control-border)] bg-[var(--bg-surface)] px-3 text-[12.5px] text-[var(--text)] transition-all duration-[var(--dur-micro)] hover:border-[var(--accent)] hover:bg-[var(--accent-soft)]"
            @click="panel = panel === 'fields' ? null : 'fields'"
          >
            <Eye :size="13" />
            字段
          </button>
        </template>
        <FieldsPanel :fields="fields" :view="view" @apply="persist" />
      </Popover>
    </template>

    <div class="flex-1" />

    <Popover :open="densityOpen" width="160" placement="bottom-end" @close="densityOpen = false">
      <template #trigger>
        <button
          class="flex h-8 items-center gap-1.5 rounded-[9px] border border-[var(--control-border)] bg-[var(--bg-surface)] px-3 text-[12.5px] text-[var(--text)] transition-all duration-[var(--dur-micro)] hover:border-[var(--accent)] hover:bg-[var(--accent-soft)]"
          @click="densityOpen = true"
        >
          <ArrowDownWideNarrow :size="13" />
          <span class="hidden lg:block">密度</span>
        </button>
      </template>
      <div>
        <button
          v-for="d in densities"
          :key="d.key"
          class="flex w-full items-center rounded-[8px] px-2.5 h-8 text-[13px] hover:bg-[var(--bg-hover)]"
          :class="view.config.density === d.key ? 'text-[var(--accent)] font-medium' : ''"
          @click="setDensity(d.key)"
        >
          {{ d.label }}
        </button>
      </div>
    </Popover>
  </div>

  <Dialog :open="renameOpen" title="重命名视图" @close="renameOpen = false">
    <Input :model-value="renameValue" @update:model-value="renameValue = $event" @keydown.enter="renameOpen = false; viewStore.rename(view.id, renameValue)" />
    <template #footer>
      <Button @click="renameOpen = false">取消</Button>
      <Button variant="primary" @click="renameOpen = false; viewStore.rename(view.id, renameValue)">保存</Button>
    </template>
  </Dialog>

  <Dialog :open="createOpen" title="新建视图" :width="420" @close="createOpen = false">
    <div class="space-y-3">
      <Input v-model="newViewName" placeholder="视图名称，如 本周聚焦" />
      <div class="grid grid-cols-2 gap-2">
        <button
          class="flex items-center gap-2 rounded-[10px] border p-3 text-[13px]"
          :class="newViewType === 'table' ? 'border-[var(--accent)] bg-[var(--accent-soft)]' : 'border-[var(--border)]'"
          @click="newViewType = 'table'"
        >
          <Rows3 :size="16" /> 表格视图
        </button>
        <button
          class="flex items-center gap-2 rounded-[10px] border p-3 text-[13px]"
          :class="newViewType === 'board' ? 'border-[var(--accent)] bg-[var(--accent-soft)]' : 'border-[var(--border)]'"
          @click="newViewType = 'board'"
        >
          <LayoutGrid :size="16" /> 看板视图
        </button>
      </div>
    </div>
    <template #footer>
      <Button @click="createOpen = false">取消</Button>
      <Button variant="primary" @click="confirmCreate">创建</Button>
    </template>
  </Dialog>
</template>
