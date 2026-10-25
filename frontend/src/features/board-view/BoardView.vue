<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useMediaQuery } from '@vueuse/core'
import { Plus, Timer } from 'lucide-vue-next'
import type { Field, FieldOption, ViewConfig } from '@/shared/types'
import type { Task } from '@/entities/task/types'
import { useTaskStore } from '@/entities/task/store'
import { useViewStore } from '@/entities/view/store'
import { usePomodoroStore } from '@/stores/pomodoro'
import { useToastStore } from '@/shared/ui/toast-store'
import { cloneConfig } from '@/shared/lib/view-config'
import { applyFilters } from '@/shared/lib/query'
import { useStartFocus } from '@/shared/lib/useStartFocus'
import { findOption, isEmptyValue } from '@/shared/lib/values'
import EmptyState from '@/shared/ui/EmptyState.vue'
import Tooltip from '@/shared/ui/Tooltip.vue'
import CellValue from '@/features/table-view/CellValue.vue'
import { taskApi } from '@/entities/task/api'
import { fieldLabel } from '@/entities/field/labels'

const props = defineProps<{
  projectId: string
  fields: Field[]
  tasks: Task[]
  view: { id: string }
  config: ViewConfig
}>()

const router = useRouter()
const taskStore = useTaskStore()
const viewStore = useViewStore()
const toastStore = useToastStore()
const pomodoroStore = usePomodoroStore()
const { startFocusFor } = useStartFocus()
const isMobile = useMediaQuery('(max-width: 767px)')

const groupFieldId = computed(
  () => props.config.board.groupFieldId ?? props.config.groupBy ?? null,
)
const groupField = computed<Field | null>(() =>
  groupFieldId.value ? props.fields.find((f) => f.id === groupFieldId.value) ?? null : null,
)

interface Column {
  key: string | null
  name: string
  option: FieldOption | null
  tasks: Task[]
}

const columns = computed<Column[]>(() => {
  if (!groupField.value || groupField.value.type !== 'select') return []
  const cols: Column[] = groupField.value.options.map((option) => ({
    key: option.id,
    name: option.name,
    option,
    tasks: [],
  }))
  cols.push({ key: null, name: '未分组', option: null, tasks: [] })
  // 子任务跟随父任务管理，不作为独立看板卡片展示。
  // 带过滤条件时后端可能返回仅作为层级上下文的父任务，卡片只保留命中筛选的顶层任务
  const topTasks = props.tasks.filter((t) => !t.parentId)
  const conditions = props.config.filters.conditions
  const cardTasks =
    conditions.length > 0
      ? applyFilters(
          topTasks,
          conditions,
          props.config.filters.conjunction,
          (id) => props.fields.find((f) => f.id === id),
        )
      : topTasks
  for (const task of cardTasks) {
    const v = task.values[groupField.value.id]
    if (isEmptyValue(v)) {
      cols[cols.length - 1].tasks.push(task)
    } else {
      const col = cols.find((c) => c.key === String(v))
      if (col) col.tasks.push(task)
      else cols[cols.length - 1].tasks.push(task)
    }
  }
  for (const col of cols) {
    col.tasks.sort((a, b) => a.sort - b.sort)
  }
  return cols
})

const cardFieldList = computed<Field[]>(() =>
  props.config.board.cardFields
    .map((id) => props.fields.find((f) => f.id === id))
    .filter((f): f is Field => !!f),
)

/* group field chooser */
const selectFieldOpen = ref(false)
async function chooseGroupField(fieldId: string) {
  selectFieldOpen.value = false
  const next = cloneConfig(props.config)
  next.board.groupFieldId = fieldId
  if (!next.groupBy) next.groupBy = fieldId
  if (next.board.cardFields.length === 0) {
    next.board.cardFields = props.fields
      .filter((f) => !(f.isBuiltin && f.name === 'title') && f.id !== fieldId)
      .slice(0, 2)
      .map((f) => f.id)
  }
  try {
    await viewStore.saveConfig(props.view.id, next)
  } catch {
    toastStore.error('配置保存失败')
  }
}

/* ---------- drag ---------- */
interface DragState {
  taskId: string
  fromColumn: string | null
  picked: boolean
  x: number
  y: number
  targetColumn: string | null
  afterTaskId: string | null
  pressTimer: number
}
const drag = ref<DragState | null>(null)

function onPointerDown(task: Task, columnKey: string | null, e: PointerEvent) {
  if (e.button !== 0) return
  const state: DragState = {
    taskId: task.id,
    fromColumn: columnKey,
    picked: false,
    x: e.clientX,
    y: e.clientY,
    targetColumn: columnKey,
    afterTaskId: null,
    pressTimer: window.setTimeout(() => {
      state.picked = true
    }, 120),
  }
  drag.value = state

  function move(ev: PointerEvent) {
    state.x = ev.clientX
    state.y = ev.clientY
    if (!state.picked) return
    const elBelow = document
      .elementFromPoint(ev.clientX, ev.clientY)
      ?.closest('[data-column-key]') as HTMLElement | null
    if (elBelow) {
      state.targetColumn = elBelow.dataset.columnKey === '__null__' ? null : elBelow.dataset.columnKey!
      const cardBelow = document
        .elementFromPoint(ev.clientX, ev.clientY)
        ?.closest('[data-task-id]') as HTMLElement | null
      if (cardBelow && cardBelow.dataset.taskId !== task.id) {
        state.afterTaskId = cardBelow.dataset.taskId!
      } else {
        state.afterTaskId = null
      }
    }
  }
  async function up() {
    window.clearTimeout(state.pressTimer)
    window.removeEventListener('pointermove', move)
    window.removeEventListener('pointerup', up)
    if (state.picked) await finishDrag(state)
    drag.value = null
  }
  window.addEventListener('pointermove', move)
  window.addEventListener('pointerup', up)
}

async function finishDrag(state: DragState) {
  const groupChanged = state.targetColumn !== state.fromColumn
  const optimisticTask = taskStore.getTask(state.taskId)
  const previousValue =
    optimisticTask && groupField.value
      ? optimisticTask.values[groupField.value.id]
      : undefined
  try {
    if (groupChanged && groupField.value) {
      await taskStore.setFieldValue(state.taskId, groupField.value.id, state.targetColumn)
    }
    await taskApi.move({
      taskId: state.taskId,
      projectId: props.projectId,
      afterTaskId: state.afterTaskId,
      groupFieldId: groupFieldId.value ?? undefined,
      groupValue: state.targetColumn,
    })
    await taskStore.loadFor(props.projectId, props.view.id)
  } catch {
    if (optimisticTask && groupField.value) {
      optimisticTask.values[groupField.value.id] = previousValue ?? null
    }
    toastStore.error('拖动失败，已回弹')
  }
}

/* ---------- 列底快速添加：复用建任务 + 分组字段 POST，不新增接口 ---------- */
const addingFor = ref<string | null>(null)
const draftTitle = ref('')

function startAdd(columnKey: string | null) {
  addingFor.value = columnKey ?? '__null__'
  draftTitle.value = ''
}
function cancelAdd() {
  addingFor.value = null
  draftTitle.value = ''
}
async function submitAdd() {
  const title = draftTitle.value.trim()
  const targetKey = addingFor.value
  addingFor.value = null
  draftTitle.value = ''
  if (!title || !groupField.value || !targetKey) return
  try {
    const task = await taskStore.create(props.projectId, { title })
    await taskStore.setFieldValue(
      task.id,
      groupField.value.id,
      targetKey === '__null__' ? null : targetKey,
    )
    await taskStore.loadFor(props.projectId, props.view.id)
  } catch {
    toastStore.error('创建失败，请重试')
  }
}

function openTask(task: Task) {
  router.push(`/p/${props.projectId}/task/${task.id}`)
}

const isDragCard = (id: string): boolean => drag.value?.taskId === id && drag.value.picked
</script>

<template>
  <div class="h-full bg-[var(--bg-app)]">
    <div v-if="!groupField" class="h-full">
      <EmptyState
        title="选择一个单选字段分列"
        hint="看板按字段选项分列，例如按「状态」分列；可在工具栏「状态」中管理本项目的状态选项。"
        cta="选择分组字段"
        @action="selectFieldOpen = true"
      />
    </div>

    <div
      v-else
      class="flex h-full gap-3 overflow-x-auto overflow-y-hidden p-3"
      :class="isMobile ? 'snap-x' : ''"
    >
      <div
        v-for="column in columns"
        :key="column.key ?? '__null__'"
        :data-column-key="column.key ?? '__null__'"
        class="flex w-[272px] shrink-0 flex-col overflow-hidden rounded-[12px] border border-[var(--border)] bg-[var(--bg-surface)]"
        :class="[
          isMobile ? 'snap-start' : '',
          drag?.picked && drag.targetColumn === column.key ? 'ring-2 ring-[var(--accent)]' : '',
        ]"
      >
        <div class="flex h-9 shrink-0 items-center gap-2 border-b border-[var(--border)] px-3">
          <span
            v-if="column.option"
            class="h-1.5 w-1.5 rounded-full"
            :style="{ background: `var(--tag-${column.option.color}-dot)` }"
          />
          <span class="flex-1 truncate text-[13px] font-semibold text-[var(--text-strong)]">{{ column.name }}</span>
          <span class="text-[12px] text-[var(--text-muted)] tnum">{{ column.tasks.length }}</span>
        </div>

        <div class="min-h-0 flex-1 space-y-1.5 overflow-y-auto px-1.5 py-1.5">
          <article
            v-for="task in column.tasks"
            :key="task.id"
            :data-task-id="task.id"
            class="group relative cursor-grab select-none rounded-[8px] bg-[var(--bg-subtle)] p-2 transition-colors hover:bg-[var(--bg-selected)]"
            :class="[
              isDragCard(task.id) ? 'opacity-25' : '',
              drag?.picked && drag.afterTaskId === task.id && drag.targetColumn === column.key ? 'mt-8' : '',
            ]"
            @pointerdown="onPointerDown(task, column.key, $event)"
            @click="!drag?.picked && openTask(task)"
          >
            <span
              v-if="pomodoroStore.phase !== 'idle' && pomodoroStore.linkedTaskId === task.id"
              class="absolute right-1.5 top-1.5 flex h-6 w-6 items-center justify-center"
            >
              <span class="h-1.5 w-1.5 rounded-full bg-[var(--success)]" />
            </span>
            <Tooltip v-else text="开始专注">
              <button
                class="focus-start-btn absolute right-1.5 top-1.5 flex h-6 w-6 items-center justify-center rounded-[8px] text-[var(--text-muted)] opacity-0 transition-opacity hover:bg-[var(--bg-hover)] hover:text-[var(--text)] group-hover:opacity-100"
                @pointerdown.stop
                @click.stop="startFocusFor(task.id)"
              >
                <Timer :size="13" />
              </button>
            </Tooltip>
            <p class="mb-1 pr-6 text-[13px] leading-snug text-[var(--text-strong)]">{{ task.title }}</p>
            <div v-if="cardFieldList.length" class="flex flex-wrap items-center gap-1.5">
              <CellValue
                v-for="field in cardFieldList"
                :key="field.id"
                :field="field"
                :value="task.values[field.id]"
              />
            </div>
          </article>
          <div
            v-if="drag?.picked && drag.targetColumn === column.key && drag.afterTaskId === null"
            class="h-12 rounded-[8px] border-2 border-dashed border-[var(--accent)] bg-[var(--accent-soft)]"
          />
        </div>

        <div class="shrink-0 border-t border-[var(--border)] p-1.5">
          <div v-if="addingFor === (column.key ?? '__null__')" class="flex items-center gap-1">
            <input
              v-model="draftTitle"
              autofocus
              class="h-7 flex-1 rounded-[8px] bg-[var(--bg-subtle)] px-2 text-[13px] text-[var(--text-strong)] outline-none placeholder:text-[var(--text-faint)] focus:ring-2 focus:ring-[var(--border-strong)]"
              placeholder="任务标题，回车创建"
              @keydown.enter.prevent="submitAdd"
              @keydown.esc.prevent="cancelAdd"
              @blur="cancelAdd"
            />
          </div>
          <button
            v-else
            class="flex h-7 w-full items-center gap-1.5 rounded-[8px] px-2 text-[12px] text-[var(--text-muted)] transition-colors hover:bg-[var(--bg-hover)] hover:text-[var(--text)]"
            @click="startAdd(column.key)"
          >
            <Plus :size="13" />
            添加任务
          </button>
        </div>
      </div>
    </div>
  </div>

  <Teleport to="body">
    <div
      v-if="drag?.picked && taskStore.getTask(drag.taskId)"
      class="pointer-events-none fixed z-[180] w-[256px] rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)] p-2.5"
      :style="{
        left: `${drag.x - 128}px`,
        top: `${drag.y - 18}px`,
        transform: 'scale(1.02) rotate(-1deg)',
        boxShadow: 'var(--shadow-pop)',
        transition: 'transform 160ms var(--ease-spring)',
      }"
    >
      <p class="text-[13px] font-medium text-[var(--text-strong)]">{{ taskStore.getTask(drag.taskId)!.title }}</p>
    </div>
    <div
      v-if="selectFieldOpen"
      class="fixed inset-0 z-[120] flex items-center justify-center bg-black/30 p-4"
      @click.self="selectFieldOpen = false"
    >
      <div class="w-[320px] rounded-[12px] bg-[var(--bg-surface)] p-1.5 shadow-[var(--shadow-pop)] anim-pop">
        <p class="px-3 py-2 text-[13px] font-semibold">选择看板分组字段</p>
        <button
          v-for="field in fields.filter((f) => f.type === 'select')"
          :key="field.id"
          class="flex h-9 w-full items-center gap-2 rounded-[8px] px-3 text-[13px] hover:bg-[var(--bg-hover)]"
          @click="chooseGroupField(field.id)"
        >
          {{ fieldLabel(field) }}
        </button>
        <p v-if="fields.every((f) => f.type !== 'select')" class="px-3 py-4 text-[12px] text-[var(--text-muted)]">
          项目中还没有单选字段，需要先在字段管理里新建一个。
        </p>
      </div>
    </div>
  </Teleport>
</template>

<style scoped>
/* 触屏设备无 hover 态：看板卡片专注按钮常显 */
@media (hover: none) {
  .focus-start-btn {
    opacity: 1;
  }
}
</style>
