<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useMediaQuery } from '@vueuse/core'
import {
  ArrowDown,
  ArrowUp,
  ArrowUpDown,
  ChevronRight,
  EyeOff,
  FileText,
  GripVertical,
  Plus,
} from 'lucide-vue-next'
import type { Field, FieldValue, View, ViewConfig } from '@/shared/types'
import type { Task } from '@/entities/task/types'
import { useTaskStore } from '@/entities/task/store'
import { useViewStore } from '@/entities/view/store'
import { useToastStore } from '@/shared/ui/toast-store'
import { cloneConfig } from '@/shared/lib/view-config'
import { useVariableVirtual } from '@/shared/lib/useVariableVirtual'
import { buildTableModel, collapseKeyOf, type FlatEntry } from './table-model'
import CellValue from './CellValue.vue'
import CellEditor from './CellEditor.vue'
import EmptyState from '@/shared/ui/EmptyState.vue'
import Dropdown from '@/shared/ui/Dropdown.vue'
import type { DropdownItem } from '@/shared/ui/Dropdown.vue'
import { findOption } from '@/shared/lib/values'

const props = defineProps<{
  projectId: string
  fields: Field[]
  tasks: Task[]
  view: View
  config: ViewConfig
  fieldResolver: (id: string) => Field | undefined
}>()

const router = useRouter()
const taskStore = useTaskStore()
const viewStore = useViewStore()
const toastStore = useToastStore()
const isMobile = useMediaQuery('(max-width: 767px)')

const rowHeights = { compact: 40, comfortable: 48, cozy: 60 } as const
const GROUP_HEADER = 36

const model = computed(() => buildTableModel(props.tasks, props.fields, props.config))
const rowHeight = computed(() => rowHeights[props.config.density])

const vItems = computed(() =>
  model.value.flat.map((entry: FlatEntry) => ({
    height: entry.type === 'header' ? GROUP_HEADER : rowHeight.value,
  })),
)

const scrollRef = ref<HTMLElement | null>(null)
const { startIndex, endIndex, totalHeight, offsetY, indexAt, scrollTop } = useVariableVirtual(
  scrollRef,
  vItems,
  8,
)
const visibleEntries = computed(() => model.value.flat.slice(startIndex.value, endIndex.value))
const mobileRows = computed<Task[]>(() =>
  model.value.flat.flatMap((e) => (e.type === 'row' ? [e.task] : [])),
)

/* ---------- columns ---------- */
const titleField = computed<Field | undefined>(() =>
  props.fields.find((f) => f.isBuiltin && f.name === 'title'),
)
const TITLE_ID = computed(() => titleField.value?.id ?? 'title')
const columns = computed<Field[]>(() => {
  const visible = props.config.visibleFields
  return props.fields.filter((f) => {
    if (f.id === TITLE_ID.value) return true
    if (visible && visible.length > 0) return visible.includes(f.id)
    return !f.hiddenDefault
  })
})

function colWidth(field: Field): number {
  const custom = props.config.fieldWidths[field.id]
  if (custom) return custom
  if (field.width) return field.width
  if (field.id === TITLE_ID.value) return 280
  if (field.type === 'longtext') return 220
  return 168
}

function isTitleId(id: string): boolean {
  return id === TITLE_ID.value
}

/* ---------- editing ---------- */
const editing = ref<{ taskId: string; fieldId: string } | null>(null)
const justSaved = ref<Set<string>>(new Set())

function startEdit(task: Task, fieldId: string) {
  editing.value = { taskId: task.id, fieldId }
}
function cancelEdit() {
  editing.value = null
}
async function commitEdit(value: FieldValue) {
  const target = editing.value
  editing.value = null
  if (!target) return
  const field = props.fieldResolver(target.fieldId)
  if (!field) return
  const key = `${target.taskId}:${target.fieldId}`
  try {
    await taskStore.setFieldValue(target.taskId, target.fieldId, value)
    if (isTitleId(target.fieldId)) {
      const updated = taskStore.getTask(target.taskId)
      if (updated) updated.title = String(value)
    }
    justSaved.value.add(key)
    window.setTimeout(() => justSaved.value.delete(key), 600)
  } catch {
    toastStore.error('保存失败，已回滚')
  }
}

/* ---------- selection ---------- */
const selected = ref<Set<string>>(new Set())
let lastSelectedIndex: number | null = null

function rowEntries(): { entry: FlatEntry; index: number }[] {
  const out: { entry: FlatEntry; index: number }[] = []
  model.value.flat.forEach((entry, index) => {
    if (entry.type === 'row') out.push({ entry, index })
  })
  return out
}

function selectRow(taskId: string, event: MouseEvent, index: number) {
  if (event.shiftKey && lastSelectedIndex !== null) {
    const rows = rowEntries()
    const from = rows.findIndex((r) => r.index === lastSelectedIndex)
    const to = rows.findIndex((r) => r.index === index)
    const [lo, hi] = [Math.min(from, to), Math.max(from, to)]
    if (event.metaKey || event.ctrlKey) {
      for (let i = lo; i <= hi; i++) {
        const entry = rows[i]?.entry
        if (entry?.type === 'row') selected.value.add(entry.task.id)
      }
    } else {
      selected.value = new Set()
      for (let i = lo; i <= hi; i++) {
        const entry = rows[i]?.entry
        if (entry?.type === 'row') selected.value.add(entry.task.id)
      }
    }
  } else if (event.metaKey || event.ctrlKey) {
    if (selected.value.has(taskId)) selected.value.delete(taskId)
    else selected.value.add(taskId)
    selected.value = new Set(selected.value)
  } else {
    selected.value = new Set([taskId])
  }
  lastSelectedIndex = index
}

/* ---------- TSV copy ---------- */
function onContainerKeydown(e: KeyboardEvent) {
  if (editing.value) return
  if ((e.metaKey || e.ctrlKey) && (e.key === 'c' || e.code === 'KeyC')) {
    if (selected.value.size === 0) return
    const rows = rowEntries()
      .filter((r) => r.entry.type === 'row' && selected.value.has(r.entry.task.id))
      .map((r) => {
        const task = (r.entry as { task: Task }).task
        return columns.value
          .map((f) => tsvCell(task, f))
          .join('\t')
      })
    if (rows.length) {
      void navigator.clipboard.writeText(rows.join('\n'))
      toastStore.success(`已复制 ${rows.length} 行（TSV）`)
      e.preventDefault()
    }
  } else if (e.key === 'Enter' && selected.value.size === 1) {
    const id = [...selected.value][0]
    const task = taskStore.getTask(id)
    if (task) startEdit(task, TITLE_ID.value)
  } else if ((e.key === 'c' || e.key === 'C') && selected.value.size === 0) {
    void newTask()
  }
}

function tsvCell(task: Task, field: Field): string {
  const v = task.values[field.id]
  if (v === null || v === undefined) return ''
  if (field.type === 'select') {
    const opt = findOption(field, String(v))
    return opt ? opt.name : String(v)
  }
  if (Array.isArray(v)) {
    return v
      .map((id) => findOption(field, id)?.name ?? id)
      .join(', ')
  }
  return String(v).replace(/\t|\n/g, ' ')
}

/* ---------- grouping ---------- */
function toggleGroup(groupKey: string | null) {
  const config = cloneConfig(props.config)
  const key = collapseKeyOf(groupKey)
  if (config.groupCollapsed.includes(key)) {
    config.groupCollapsed = config.groupCollapsed.filter((k) => k !== key)
  } else {
    config.groupCollapsed = [...config.groupCollapsed, key]
  }
  void persist(config)
}

function groupLabel(groupKey: string | null, tasksInGroup: Task[]): string {
  if (groupKey === null) return '未分组'
  if (props.config.groupBy) {
    const field = props.fieldResolver(props.config.groupBy)
    if (field) {
      if (field.type === 'select') {
        return findOption(field, groupKey)?.name ?? groupKey
      }
      if (field.type === 'multi_select') {
        return groupKey
          .split('|')
          .map((id) => findOption(field, id)?.name ?? id)
          .join(', ')
      }
    }
  }
  void tasksInGroup
  return groupKey
}

/* ---------- persist config ---------- */
async function persist(config: ViewConfig) {
  try {
    await viewStore.saveConfig(props.view.id, config)
  } catch {
    toastStore.error('视图配置保存失败')
  }
}

/* ---------- column header menu ---------- */
const headerMenuField = ref<string | null>(null)
const headerMenuItems = computed<DropdownItem[]>(() => {
  const fieldId = headerMenuField.value
  if (!fieldId) return []
  const alreadySorted = props.config.sorts.some((s) => s.fieldId === fieldId)
  const items: DropdownItem[] = [
    { key: 'asc', label: '升序', icon: ArrowUp },
    { key: 'desc', label: '降序', icon: ArrowDown },
  ]
  if (!alreadySorted) items.push({ key: 'add-sort', label: '再添加一个排序', icon: ArrowUpDown })
  items.push({ key: 'group', label: '按此列分组', icon: ChevronRight })
  if (fieldId !== TITLE_ID.value) {
    items.push({ key: 'hide', label: '隐藏列', icon: EyeOff, divider: true })
  }
  return items
})

async function onHeaderMenuSelect(key: string) {
  const fieldId = headerMenuField.value
  headerMenuField.value = null
  if (!fieldId) return
  const config = cloneConfig(props.config)
  if (key === 'asc' || key === 'desc') {
    config.sorts = [{ fieldId, dir: key === 'asc' ? 'asc' : 'desc' }]
  } else if (key === 'add-sort') {
    config.sorts = [...config.sorts, { fieldId, dir: 'asc' }]
  } else if (key === 'group') {
    config.groupBy = fieldId
    config.groupCollapsed = []
  } else if (key === 'hide') {
    const visible = new Set(config.visibleFields ?? columns.value.map((f) => f.id))
    visible.delete(fieldId)
    config.visibleFields = [...visible]
  }
  await persist(config)
}

/* ---------- column resize ---------- */
const resizingField = ref<string | null>(null)
function startResize(fieldId: string, e: PointerEvent) {
  e.preventDefault()
  e.stopPropagation()
  resizingField.value = fieldId
  const startX = e.clientX
  const startWidth = colWidth(props.fields.find((f) => f.id === fieldId)!)
  function move(ev: PointerEvent) {
    const next = Math.max(120, startWidth + ev.clientX - startX)
    const config = cloneConfig(props.view.config)
    config.fieldWidths = { ...config.fieldWidths, [fieldId]: next }
    void viewStore.saveConfig(props.view.id, config)
  }
  function up() {
    resizingField.value = null
    window.removeEventListener('pointermove', move)
    window.removeEventListener('pointerup', up)
  }
  window.addEventListener('pointermove', move)
  window.addEventListener('pointerup', up)
}

/* ---------- row drag ---------- */
const dragState = ref<{
  taskId: string
  pointerY: number
  fromFlatIndex: number
} | null>(null)
const dropTargetIndex = ref<number | null>(null)

function startRowDrag(taskId: string, e: PointerEvent, flatIndex: number) {
  e.preventDefault()
  e.stopPropagation()
  const state = { taskId, pointerY: e.clientY, fromFlatIndex: flatIndex }
  dragState.value = state

  function move(ev: PointerEvent) {
    if (!dragState.value || !scrollRef.value) return
    const rect = scrollRef.value.getBoundingClientRect()
    const yInScroll = ev.clientY - rect.top + scrollTop.value
    const idx = indexAt(yInScroll)
    dropTargetIndex.value = idx
  }
  async function up() {
    window.removeEventListener('pointermove', move)
    window.removeEventListener('pointerup', up)
    await finishDrag()
    dragState.value = null
    dropTargetIndex.value = null
  }
  window.addEventListener('pointermove', move)
  window.addEventListener('pointerup', up)
}

async function finishDrag() {
  const state = dragState.value
  const targetIdx = dropTargetIndex.value
  if (!state || targetIdx === null || targetIdx === state.fromFlatIndex) return
  const entry = model.value.flat[targetIdx]
  let afterTaskId: string | null = null
  let groupValue: FieldValue | undefined
  if (entry?.type === 'header') {
    afterTaskId = null
    if (props.config.groupBy) {
      groupValue = entry.groupKey
    }
  } else if (entry?.type === 'row') {
    afterTaskId = entry.task.id
    if (props.config.groupBy) {
      const gv = entry.task.values[props.config.groupBy]
      groupValue = gv ?? null
    }
  }
  try {
    await taskApi_move(state.taskId, afterTaskId, groupValue)
    await taskStore.loadFor(props.projectId, props.view.id)
  } catch {
    toastStore.error('移动失败，请重试')
    await taskStore.loadFor(props.projectId, props.view.id)
  }
}

import { taskApi } from '@/entities/task/api'
function taskApi_move(taskId: string, afterTaskId: string | null, groupValue?: FieldValue) {
  return taskApi.move({
    taskId,
    projectId: props.projectId,
    afterTaskId,
    groupFieldId: props.config.groupBy ?? undefined,
    groupValue,
  })
}

/* ---------- new task ---------- */
const newTitle = ref('')
async function newTask(): Promise<Task | undefined> {
  const task = await taskStore.create(props.projectId, { title: '未命名任务' })
  await taskStore.loadFor(props.projectId, props.view.id)
  return task
}
async function submitNew() {
  const title = newTitle.value.trim()
  if (!title) return
  await taskStore.create(props.projectId, { title })
  newTitle.value = ''
  await taskStore.loadFor(props.projectId, props.view.id)
  scrollRef.value?.scrollTo({ top: totalHeight.value })
}

/* ---------- open detail ---------- */
function openTask(task: Task) {
  router.push(`/p/${props.projectId}/task/${task.id}`)
}

/* ---------- clear filters ---------- */
async function clearFilters() {
  const config = cloneConfig(props.config)
  config.filters = { conjunction: 'and', conditions: [] }
  await persist(config)
}
</script>

<template>
  <!-- ============ Mobile: card list ============ -->
  <div v-if="isMobile" class="h-full overflow-y-auto p-3 space-y-2 pb-20">
    <article
      v-for="task in mobileRows"
      :key="task.id"
      class="rounded-[12px] border border-[var(--border)] bg-[var(--bg-surface)] p-3 active:scale-[0.99] transition-transform"
      @click="openTask(task)"
    >
      <p class="text-[14px] font-medium text-[var(--text-strong)] mb-2">
        {{ task.title }}
      </p>
      <div class="flex flex-wrap gap-1.5">
        <template v-for="field in columns.slice(1, 4)" :key="field.id">
          <CellValue :field="field" :value="task.values[field.id]" />
        </template>
      </div>
    </article>
    <div v-if="model.flat.length === 0" class="pt-10">
      <EmptyState title="还没有任务" hint="点击右上角新建任务，开始录入。" />
    </div>
  </div>

  <!-- ============ Desktop: virtual table ============ -->
  <div v-else class="flex h-full flex-col bg-[var(--bg-app)]">
    <div
      ref="scrollRef"
      class="min-h-0 flex-1 overflow-auto"
      @keydown="onContainerKeydown"
      tabindex="0"
    >
      <!-- header row -->
      <div class="sticky top-0 z-40">
        <div
          class="flex items-center border-b border-[var(--border)] bg-[var(--bg-subtle)]"
        >
          <div class="flex h-9 w-10 shrink-0 items-center justify-center text-[11px] text-[var(--text-faint)] tnum">#</div>
          <div
            v-for="field in columns"
            :key="field.id"
            class="group relative flex h-9 shrink-0 items-center px-2.5"
            :style="{ width: `${colWidth(field)}px` }"
          >
            <span class="truncate text-[12px] font-medium text-[var(--text-muted)] flex-1">
              {{ isTitleId(field.id) ? '任务名' : field.name }}
            </span>
            <Dropdown
              :open="headerMenuField === field.id"
              placement="bottom-start"
              :items="headerMenuItems"
              @close="headerMenuField = null"
              @select="onHeaderMenuSelect"
            >
              <template #trigger>
                <button
                  class="rounded-[5px] p-0.5 text-[var(--text-muted)] opacity-0 transition-opacity hover:bg-[var(--bg-surface)] group-hover:opacity-100"
                  @click.stop="headerMenuField = field.id"
                >
                  <ChevronRight :size="13" class="rotate-90" />
                </button>
              </template>
            </Dropdown>
            <button
              class="absolute right-[-4px] top-1/2 z-10 h-5 w-2 -translate-y-1/2 cursor-col-resize opacity-0 group-hover:opacity-100"
              :class="resizingField === field.id ? 'opacity-100' : ''"
              @pointerdown="startResize(field.id, $event)"
            >
              <span class="absolute right-0 top-0 h-full w-[2px] bg-[var(--accent)]" :class="resizingField === field.id ? 'opacity-100' : 'opacity-0'" />
            </button>
          </div>
        </div>
      </div>

      <!-- virtual body -->
      <div v-if="model.flat.length > 0" :style="{ height: `${totalHeight}px`, position: 'relative' }">
        <div :style="{ transform: `translateY(${offsetY}px)` }">
          <template v-for="(entry, i) in visibleEntries" :key="i">
            <!-- group header -->
            <div
              v-if="entry.type === 'header'"
              :style="{ height: `${GROUP_HEADER}px` }"
              class="flex z-30 items-center gap-1.5 border-b border-[var(--border)] bg-[var(--bg-subtle)] px-2"
            >
              <button
                class="rounded-[5px] p-0.5 text-[var(--text-muted)] hover:text-[var(--text)]"
                @click="toggleGroup(entry.groupKey)"
              >
                <ChevronRight
                  :size="14"
                  class="transition-transform duration-[var(--dur-group)]"
                  :class="config.groupCollapsed.includes(collapseKeyOf(entry.groupKey)) ? '' : 'rotate-90'"
                />
              </button>
              <span class="text-[12.5px] font-semibold text-[var(--text-strong)]">
                {{ groupLabel(entry.groupKey, entry.tasks) }}
              </span>
              <span class="text-[12px] text-[var(--text-muted)] tnum">{{ entry.count }}</span>
            </div>

            <!-- data row -->
            <div
              v-else
              :style="{ height: `${rowHeight}px` }"
              class="group flex items-center border-b border-[var(--border)] transition-colors duration-[var(--dur-micro)]"
              :class="[
                selected.has(entry.task.id) ? 'bg-[var(--bg-selected)]' : 'hover:bg-[var(--bg-hover)]',
                entry.task.hasContent ? 'has-detail-row' : '',
              ]"
              @click="selectRow(entry.task.id, $event, startIndex + i)"
              @dblclick="startEdit(entry.task, TITLE_ID)"
            >
              <div class="relative flex w-10 shrink-0 items-center justify-center">
                <button
                  class="text-[11px] text-[var(--text-faint)] tnum opacity-100 group-hover:opacity-0"
                  @click.stop="selectRow(entry.task.id, $event, startIndex + i)"
                >
                  ●
                </button>
                <GripVertical
                  :size="13"
                  class="absolute text-[var(--text-faint)] opacity-0 transition-opacity group-hover:opacity-100 cursor-grab active:cursor-grabbing"
                  @pointerdown="startRowDrag(entry.task.id, $event, startIndex + i)"
                  @click.stop
                />
              </div>
              <div
                v-for="field in columns"
                :key="field.id"
                class="relative h-full shrink-0 px-2.5 flex items-center text-[13px]"
                :style="{ width: `${colWidth(field)}px` }"
                @dblclick.stop="startEdit(entry.task, field.id)"
              >
                <CellEditor
                  v-if="editing?.taskId === entry.task.id && editing.fieldId === field.id"
                  :field="field"
                  :initial="entry.task.values[field.id]"
                  @commit="commitEdit"
                  @cancel="cancelEdit"
                />
                <template v-else>
                  <CellValue
                    v-if="!isTitleId(field.id)"
                    :field="field"
                    :value="entry.task.values[field.id]"
                  />
                  <button
                    v-else
                    class="flex w-full items-center gap-1.5 text-left text-[13px] text-[var(--text-strong)]"
                    :class="selected.has(entry.task.id) ? 'font-medium' : ''"
                    @click.stop="openTask(entry.task)"
                  >
                    <FileText
                      v-if="entry.task.hasContent"
                      :size="13"
                      class="shrink-0 text-[var(--accent)]"
                    />
                    <span class="truncate">{{ entry.task.title }}</span>
                  </button>
                  <span
                    v-if="justSaved.has(`${entry.task.id}:${field.id}`)"
                    class="absolute right-1.5 top-1 text-[var(--success)]"
                    style="animation: check-pop 200ms var(--ease-spring) both"
                  >
                    <svg width="13" height="13" viewBox="0 0 14 14" fill="none">
                      <path d="M2.5 7.5l3 3 6-7" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" />
                    </svg>
                  </span>
                </template>
              </div>
            </div>
          </template>
        </div>
      </div>

      <!-- empty states -->
      <div v-else-if="tasks.length === 0 && config.filters.conditions.length === 0" class="h-full">
        <EmptyState
          title="项目还没有任务"
          hint="在下方输入一行任务，或按 C 快速新建。三秒就能开始。"
        />
      </div>
      <div v-else class="h-full">
        <EmptyState
          variant="filter"
          title="筛选无结果"
          hint="没有任务符合当前筛选条件，试着放宽条件或清空筛选。"
          cta="清空筛选条件"
          @action="clearFilters"
        />
      </div>
    </div>

    <!-- bottom new task row -->
    <div class="shrink-0 border-t border-[var(--border)] px-3 py-2" :style="{ background: 'var(--bg-toolbar)' }">
      <div class="flex items-center gap-2">
        <button
          class="flex h-8 w-8 shrink-0 items-center justify-center rounded-[9px] bg-[var(--accent)] text-white shadow-[0_2px_8px_rgba(79,70,229,0.35)] transition-transform active:scale-95"
          @click="submitNew"
        >
          <Plus :size="16" />
        </button>
        <input
          v-model="newTitle"
          class="h-8 flex-1 rounded-[9px] border border-[var(--control-border)] bg-[var(--bg-surface)] px-3 text-[13px] outline-none transition-all placeholder:text-[var(--text-faint)] focus:border-[var(--accent)] focus:ring-2 focus:ring-[var(--accent)]/20"
          placeholder="输入任务标题，回车立即创建（其余字段可稍后在行内补）"
          @keydown.enter="submitNew"
        />
      </div>
    </div>
  </div>
</template>

<style scoped>
.has-detail-row {
  box-shadow: inset 3px 0 0 var(--accent);
}
</style>
