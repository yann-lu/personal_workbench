<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  ArrowDownWideNarrow,
  CalendarDays,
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
import { useTaskStore } from '@/entities/task/store'
import { useToastStore } from '@/shared/ui/toast-store'
import { cloneConfig, defaultViewConfig, normalizeConfig } from '@/shared/lib/view-config'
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
const taskStore = useTaskStore()
const toastStore = useToastStore()

/** 工具条按钮：无边框幽灵按钮，激活仅靠浅底，避免一条工具栏上四个方框在喊 */
function toolBtnClass(active: boolean): string {
  return active
    ? 'bg-[var(--bg-selected)] text-[var(--text-strong)]'
    : 'text-[var(--text-muted)] hover:bg-[var(--bg-hover)] hover:text-[var(--text)]'
}

const tabs = computed(() => viewStore.views(props.projectId))

/** 筛选/排序/分组面板与字段面板的数据源 */
const filterFields = computed<Field[]>(() => props.fields)

const tabMenuId = ref<string | null>(null)
const renameOpen = ref(false)
const renameValue = ref('')
const createOpen = ref(false)
const newViewName = ref('')
const newViewType = ref<'table' | 'board' | 'calendar'>('table')

type PanelKind = 'sort' | 'filter' | 'group' | 'fields' | null
const panel = ref<PanelKind>(null)

/** 统一 config 数据源：view.config 运行时可能为 JSON null（存量视图 config_json 为 NULL），normalize 后保证字段齐全 */
const cfg = computed(() => normalizeConfig(props.view.config))

function config(): ViewConfig {
  return cloneConfig(cfg.value)
}
async function persist(next: ViewConfig) {
  // 筛选在后端按视图配置执行（子任务也参与命中），筛选条件变更后必须重新拉取，
  // 否则当前页只对上次进入视图时加载的数据做前端过滤，结果不完整；
  // 排序/分组/密度等仅影响展示的配置变更不触发请求
  const filtersChanged =
    JSON.stringify(cfg.value.filters) !== JSON.stringify(next.filters)
  try {
    await viewStore.saveConfig(props.view.id, next)
    if (filtersChanged) {
      await taskStore.loadFor(props.projectId, props.view.id)
    }
  } catch {
    toastStore.error('配置保存失败')
  }
}

function openTab(id: string) {
  router.push(`/p/${props.projectId}/v/${id}`)
}

/** 新建任务并进入详情（原来在全局顶栏，现在归位到任务模块工具栏） */
async function newTask() {
  try {
    const task = await taskStore.create(props.projectId, { title: '未命名任务' })
    await router.push(`/p/${props.projectId}/task/${task.id}`)
  } catch {
    toastStore.error('创建任务失败')
  }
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

/** 计数统一走 normalize 后的 cfg：config 为 null 时保证为 0，且随配置保存实时刷新 */
const filterCount = computed(() => cfg.value.filters.conditions.length)
const sortCount = computed(() => cfg.value.sorts.length)
</script>

<template>
  <div class="flex shrink-0 flex-col border-b border-line">
        <!-- view tabs -->
    <div class="flex shrink-0 items-center gap-1 overflow-x-auto border-b border-line p-3">
      <button
        v-for="tab in tabs"
        :key="tab.id"
        class="group relative flex h-8 shrink-0 items-center gap-1.5 whitespace-nowrap rounded-[8px] px-2.5 text-[13px] transition-colors"
        :class="tab.id === view.id ? 'bg-accent-soft text-accent font-semibold' : 'text-[var(--text-muted)] hover:bg-[var(--bg-hover)] hover:text-[var(--text)]'"
        @click="openTab(tab.id)"
      >
        <CalendarDays v-if="tab.type === 'calendar'" :size="13" />
        <LayoutGrid v-else-if="tab.type === 'board'" :size="13" />
        <Rows3 v-else :size="13" />
        <span class="max-w-48 truncate" :title="tab.name">{{ tab.name }}</span>
        <Dropdown
          :open="tabMenuId === tab.id"
          placement="bottom-start"
          :width="172"
          @close="tabMenuId = null"
          @select="onTabMenu"
        >
          <template #trigger>
            <span
              class="rounded-[8px] p-0.5 opacity-0 group-hover:opacity-100 hover:bg-[var(--bg-subtle)]"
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
        aria-label="新建视图" @click="createOpen = true"
      >
        <Plus :size="15" />
      </button>
    </div>

    <div class="flex items-center gap-1 overflow-x-auto px-3 py-2 max-md:flex-wrap">

    <!-- config buttons (table only meaningful) -->
    <template v-if="view.type === 'table'">
      <Popover :open="panel === 'group'" width="280" @close="panel = null">
        <template #trigger>
          <button
            class="flex h-8 shrink-0 items-center gap-1.5 whitespace-nowrap rounded-[8px] px-2.5 text-[13px] transition-all duration-[var(--dur-micro)]"
            :class="toolBtnClass(!!cfg.groupBy)"
            @click="panel = panel === 'group' ? null : 'group'"
          >
            <ListFilter :size="13" />
            分组
          </button>
        </template>
        <GroupPanel :fields="filterFields" :view="view" @apply="persist" />
      </Popover>

      <Popover :open="panel === 'sort'" width="320" @close="panel = null">
        <template #trigger>
          <button
            class="flex h-8 shrink-0 items-center gap-1.5 whitespace-nowrap rounded-[8px] px-2.5 text-[13px] transition-all duration-[var(--dur-micro)]"
            :class="toolBtnClass(sortCount > 0)"
            @click="panel = panel === 'sort' ? null : 'sort'"
          >
            <ArrowDownWideNarrow :size="13" />
            排序
            <span v-if="sortCount" class="tnum flex h-4 min-w-4 items-center justify-center rounded-full bg-[var(--accent)] px-1 text-[11px] text-[var(--accent-contrast)]">{{ sortCount }}</span>
          </button>
        </template>
        <SortPanel :fields="filterFields" :view="view" @apply="persist" />
      </Popover>

      <Popover :open="panel === 'filter'" width="360" @close="panel = null">
        <template #trigger>
          <button
            class="flex h-8 shrink-0 items-center gap-1.5 whitespace-nowrap rounded-[8px] px-2.5 text-[13px] transition-all duration-[var(--dur-micro)]"
            :class="toolBtnClass(filterCount > 0)"
            @click="panel = panel === 'filter' ? null : 'filter'"
          >
            <Filter :size="13" />
            筛选
            <span v-if="filterCount" class="tnum flex h-4 min-w-4 items-center justify-center rounded-full bg-[var(--accent)] px-1 text-[11px] text-[var(--accent-contrast)]">{{ filterCount }}</span>
          </button>
        </template>
        <FilterPanel :fields="filterFields" :view="view" @apply="persist" />
      </Popover>

    </template>

    <Popover :open="panel === 'fields'" :width="376" @close="panel = null">
      <template #trigger>
        <button
          class="flex h-8 shrink-0 items-center gap-1.5 whitespace-nowrap rounded-[8px] px-2.5 text-[13px] transition-all duration-[var(--dur-micro)]"
          :class="toolBtnClass(false)"
          @click="panel = panel === 'fields' ? null : 'fields'"
        >
          <Eye :size="13" />
          字段
        </button>
      </template>
      <FieldsPanel
        :project-id="projectId"
        :fields="filterFields"
        :view="view"
        :show-visibility="view.type === 'table'"
        @apply="persist"
      />
    </Popover>

    <div class="flex-1" />

    <button class="shrink-0 whitespace-nowrap rounded-[8px] border border-[var(--border)] px-3 py-1.5 text-[12px]" @click="router.push({ path: '/requirements', query: { projectId, new: '1' } })">按需求模板创建</button>

    <button
      class="flex h-8 shrink-0 items-center gap-1.5 whitespace-nowrap rounded-[8px] bg-[var(--accent)] px-3 text-[13px] font-medium text-[var(--accent-contrast)] transition-all duration-[var(--dur-micro)] ease-[var(--ease-micro)] hover:bg-[var(--accent-hover)] active:scale-[0.97]"
      @click="newTask"
    >
      <Plus :size="14" />
      新建任务
    </button>

    <!-- 密度仅表格视图有意义（行高联动） -->
    <Popover v-if="view.type === 'table'" :open="densityOpen" width="160" placement="bottom-end" @close="densityOpen = false">
      <template #trigger>
        <button
          class="flex h-8 shrink-0 items-center gap-1.5 whitespace-nowrap rounded-[8px] px-2.5 text-[13px] transition-all duration-[var(--dur-micro)]"
          :class="toolBtnClass(false)"
          aria-label="行密度" @click="densityOpen = true"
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
          :class="cfg.density === d.key ? 'text-[var(--accent)] font-medium' : ''"
          @click="setDensity(d.key)"
        >
          {{ d.label }}
        </button>
      </div>
    </Popover>
    </div>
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
      <div class="grid grid-cols-3 gap-2">
        <button
          class="flex items-center gap-2 rounded-[8px] border p-3 text-[13px]"
          :class="newViewType === 'table' ? 'border-[var(--accent)] bg-[var(--accent-soft)]' : 'border-[var(--border)]'"
          @click="newViewType = 'table'"
        >
          <Rows3 :size="16" /> 表格视图
        </button>
        <button
          class="flex items-center gap-2 rounded-[8px] border p-3 text-[13px]"
          :class="newViewType === 'board' ? 'border-[var(--accent)] bg-[var(--accent-soft)]' : 'border-[var(--border)]'"
          @click="newViewType = 'board'"
        >
          <LayoutGrid :size="16" /> 看板视图
        </button>
        <button
          class="flex items-center gap-2 rounded-[8px] border p-3 text-[13px]"
          :class="newViewType === 'calendar' ? 'border-[var(--accent)] bg-[var(--accent-soft)]' : 'border-[var(--border)]'"
          @click="newViewType = 'calendar'"
        >
          <CalendarDays :size="16" /> 日历视图
        </button>
      </div>
    </div>
    <template #footer>
      <Button @click="createOpen = false">取消</Button>
      <Button variant="primary" @click="confirmCreate">创建</Button>
    </template>
  </Dialog>
</template>
