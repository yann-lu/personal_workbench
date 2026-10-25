<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useMediaQuery } from '@vueuse/core'
import {
  ArrowDown,
  ArrowUp,
  ArrowUpDown,
  ChevronRight,
  CornerDownRight,
  EyeOff,
  FileText,
  GripVertical,
  Plus,
  Repeat,
  Timer,
} from 'lucide-vue-next'
import type { Field, FieldValue, View, ViewConfig } from '@/shared/types'
import type { Task } from '@/entities/task/types'
import { useTaskStore } from '@/entities/task/store'
import { useViewStore } from '@/entities/view/store'
import { usePomodoroStore } from '@/stores/pomodoro'
import { useToastStore } from '@/shared/ui/toast-store'
import { cloneConfig } from '@/shared/lib/view-config'
import { useVariableVirtual } from '@/shared/lib/useVariableVirtual'
import { useStartFocus } from '@/shared/lib/useStartFocus'
import { buildTableModel, collapseKeyOf, type FlatEntry } from './table-model'
import CellValue from './CellValue.vue'
import CellEditor from './CellEditor.vue'
import EmptyState from '@/shared/ui/EmptyState.vue'
import Dropdown from '@/shared/ui/Dropdown.vue'
import type { DropdownItem } from '@/shared/ui/Dropdown.vue'
import Tooltip from '@/shared/ui/Tooltip.vue'
import { findOption } from '@/shared/lib/values'
import { fieldLabel } from '@/entities/field/labels'

const props = defineProps<{
  projectId: string
  fields: Field[]
  tasks: Task[]
  view: View
  config: ViewConfig
  fieldResolver: (id: string) => Field | undefined
  /** taskId -> { seconds, count }：专注虚拟列（__focus）渲染数据源 */
  focusSummary?: Record<string, { seconds: number; count: number }>
}>()

const router = useRouter()
const taskStore = useTaskStore()
const viewStore = useViewStore()
const toastStore = useToastStore()
const pomodoroStore = usePomodoroStore()
const { startFocusFor } = useStartFocus()
const isMobile = useMediaQuery('(max-width: 767px)')

const rowHeights = { compact: 40, comfortable: 48, cozy: 60 } as const
const GROUP_HEADER = 36

/* 折叠的父任务 ID（本地视图状态，默认全部展开）；新建子任务后自动展开其父任务 */
const collapsedTaskIds = ref<Set<string>>(new Set())
function toggleTaskCollapse(taskId: string) {
  const next = new Set(collapsedTaskIds.value)
  if (next.has(taskId)) next.delete(taskId)
  else next.add(taskId)
  collapsedTaskIds.value = next
}

const model = computed(() =>
  buildTableModel(props.tasks, props.fields, props.config, collapsedTaskIds.value),
)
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
const mobileEntries = computed<{ task: Task; depth: number }[]>(() =>
  model.value.flat.flatMap((e) =>
    e.type === 'row' ? [{ task: e.task, depth: e.depth }] : [],
  ),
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
  // 专注列为只读虚拟字段，双击不进入编辑
  if (props.fields.find((f) => f.id === fieldId)?.type === 'focus') return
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
  // 子任务跟随父任务分组，拖拽时不写分组字段，避免从父分组中消失
  const isSubtask = !!taskStore.getTask(state.taskId)?.parentId
  const entry = model.value.flat[targetIdx]
  let afterTaskId: string | null = null
  let groupValue: FieldValue | undefined
  if (entry?.type === 'header') {
    afterTaskId = null
    if (props.config.groupBy && !isSubtask) {
      groupValue = entry.groupKey
    }
  } else if (entry?.type === 'row') {
    afterTaskId = entry.task.id
    if (props.config.groupBy && !isSubtask) {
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

/* ---------- subtask ---------- */
async function addSubtask(parent: Task) {
  const created = await taskStore.create(props.projectId, {
    title: '未命名任务',
    parentId: parent.id,
  })
  collapsedTaskIds.value.delete(parent.id)
  await taskStore.loadFor(props.projectId, props.view.id)
  const saved = taskStore.getTask(created.id)
  if (saved) startEdit(saved, TITLE_ID.value)
}

/* ---------- open detail ---------- */
function openTask(task: Task) {
  router.push(`/p/${props.projectId}/task/${task.id}`)
}

/* ---------- repeat icon（title 列） ---------- */
const REPEAT_LABELS: Record<string, string> = { daily: '每天', weekly: '每周', monthly: '每月' }

/** 嵌套缩进宽度，超过 5 层不再加深，避免深层级把标题挤出可视区 */
function indentPx(depth: number): number {
  return Math.min(depth, 5) * 18
}

function repeatTipFor(rule: string): string {
  const label = REPEAT_LABELS[rule]
  return label ? `${label}重复` : '重复'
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
      v-for="entry in mobileEntries"
      :key="entry.task.id"
      class="rounded-[12px] border border-[var(--border)] bg-[var(--bg-surface)] p-3 active:scale-[0.99] transition-transform"
      :style="{ marginLeft: `${indentPx(entry.depth)}px` }"
      @click="openTask(entry.task)"
    >
      <p class="text-[14px] font-medium text-[var(--text-strong)] mb-2">
        {{ entry.task.title }}
      </p>
      <div class="flex flex-wrap gap-1.5">
        <template v-for="field in columns.slice(1, 4)" :key="field.id">
          <CellValue
            :field="field"
            :value="entry.task.values[field.id]"
            :task-id="entry.task.id"
            :focus-summary="focusSummary"
          />
        </template>
      </div>
    </article>
    <div v-if="model.flat.length === 0">
      <EmptyState title="还没有任务" hint="用右上角新建任务开始录入。" />
    </div>
  </div>

  <!-- ============ Desktop: virtual table ============ -->
  <div v-else class="flex h-full flex-col">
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
              {{ fieldLabel(field) }}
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
                  class="rounded-[8px] p-0.5 text-[var(--text-muted)] opacity-0 transition-opacity hover:bg-[var(--bg-surface)] group-hover:opacity-100"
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
          <!-- trailing: 与数据行 w-9 尾格对齐的表头占位（无内容、无交互） -->
          <div class="h-9 w-9 shrink-0" />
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
                class="rounded-[8px] p-0.5 text-[var(--text-muted)] hover:text-[var(--text)]"
                @click="toggleGroup(entry.groupKey)"
              >
                <ChevronRight
                  :size="14"
                  class="transition-transform duration-[var(--dur-group)]"
                  :class="config.groupCollapsed.includes(collapseKeyOf(entry.groupKey)) ? '' : 'rotate-90'"
                />
              </button>
              <span class="text-[12px] font-semibold text-[var(--text-strong)]">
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
                    :task-id="entry.task.id"
                    :focus-summary="focusSummary"
                  />
                  <div
                    v-else
                    class="flex w-full items-center gap-1 text-left text-[13px] text-[var(--text-strong)]"
                    :class="selected.has(entry.task.id) ? 'cursor-pointer font-medium' : 'cursor-pointer'"
                    @click.stop="openTask(entry.task)"
                  >
                    <span :style="{ width: `${indentPx(entry.depth)}px` }" class="shrink-0" />
                    <button
                      v-if="entry.hasChildren"
                      class="flex h-5 w-5 shrink-0 items-center justify-center rounded-[5px] text-[var(--text-muted)] hover:bg-[var(--bg-hover)] hover:text-[var(--text)]"
                      :title="collapsedTaskIds.has(entry.task.id) ? '展开子任务' : '折叠子任务'"
                      @click.stop="toggleTaskCollapse(entry.task.id)"
                    >
                      <ChevronRight
                        :size="13"
                        class="transition-transform duration-[var(--dur-group)]"
                        :class="collapsedTaskIds.has(entry.task.id) ? '' : 'rotate-90'"
                      />
                    </button>
                    <span v-else class="h-5 w-5 shrink-0" />
                    <FileText
                      v-if="entry.task.hasContent"
                      :size="13"
                      class="shrink-0 text-[var(--accent)]"
                    />
                    <span class="min-w-0 truncate">{{ entry.task.title }}</span>
                    <Repeat
                      v-if="entry.task.repeatRule"
                      :size="13"
                      class="shrink-0 text-[var(--text-faint)]"
                      :title="repeatTipFor(entry.task.repeatRule)"
                    />
                    <button
                      class="ml-auto flex h-5 w-5 shrink-0 items-center justify-center rounded-[5px] text-[var(--text-muted)] opacity-0 transition-opacity hover:bg-[var(--bg-hover)] hover:text-[var(--text)] group-hover:opacity-100"
                      title="添加子任务"
                      @click.stop="addSubtask(entry.task)"
                    >
                      <CornerDownRight :size="13" />
                    </button>
                  </div>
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
              <!-- trailing: 一键专注 -->
              <div class="flex h-full w-9 shrink-0 items-center justify-center">
                <span
                  v-if="pomodoroStore.phase !== 'idle' && pomodoroStore.linkedTaskId === entry.task.id"
                  class="h-1.5 w-1.5 rounded-full bg-[var(--success)]"
                />
                <Tooltip v-else text="开始专注">
                  <button
                    class="flex h-6 w-6 items-center justify-center rounded-[8px] text-[var(--text-muted)] opacity-0 transition-opacity hover:bg-[var(--bg-hover)] hover:text-[var(--text)] group-hover:opacity-100 group-focus-within:opacity-100"
                    @click.stop="startFocusFor(entry.task.id)"
                    @dblclick.stop
                  >
                    <Timer :size="14" />
                  </button>
                </Tooltip>
              </div>
            </div>
          </template>
        </div>
      </div>

      <!-- empty states -->
      <div v-else-if="tasks.length === 0 && config.filters.conditions.length === 0" class="h-full">
        <EmptyState
          title="项目还没有任务"
          hint="在下方输入一行，或按 C 新建。"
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
          class="flex h-8 w-8 shrink-0 items-center justify-center rounded-[8px] text-[var(--text-muted)] transition-colors hover:bg-[var(--bg-hover)] hover:text-[var(--text)] active:scale-95"
          @click="submitNew"
        >
          <Plus :size="16" />
        </button>
        <input
          v-model="newTitle"
          class="h-8 flex-1 rounded-[8px] border border-[var(--control-border)] bg-[var(--bg-surface)] px-3 text-[13px] outline-none transition-all placeholder:text-[var(--text-faint)] focus:border-[var(--accent)] focus:ring-2 focus:ring-[var(--accent)]/20"
          placeholder="输入任务标题，回车立即创建"
          @keydown.enter="submitNew"
        />
      </div>
    </div>
  </div>
</template>

<style scoped>
.has-detail-row {
  box-shadow: inset 2px 0 0 var(--text-muted);
}
</style>
