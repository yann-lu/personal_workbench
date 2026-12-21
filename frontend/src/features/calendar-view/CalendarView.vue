<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  addMonths,
  eachDayOfInterval,
  endOfMonth,
  endOfWeek,
  format,
  getDate,
  isSameMonth,
  isToday,
  parseISO,
  startOfMonth,
  startOfWeek,
} from 'date-fns'
import { ChevronLeft, ChevronRight, Repeat } from 'lucide-vue-next'
import type { Field, View, ViewConfig } from '@/shared/types'
import type { Task } from '@/entities/task/types'
import { useTaskStore } from '@/entities/task/store'
import { useToastStore } from '@/shared/ui/toast-store'
import { applyFilters } from '@/shared/lib/query'
import EmptyState from '@/shared/ui/EmptyState.vue'

const props = defineProps<{
  projectId: string
  fields: Field[]
  tasks: Task[]
  view: View
  config: ViewConfig
}>()

const router = useRouter()
const taskStore = useTaskStore()
const toastStore = useToastStore()

const WEEKDAYS = ['日', '一', '二', '三', '四', '五', '六']

/* ---------- 月份导航 ---------- */
const currentMonth = ref<Date>(startOfMonth(new Date()))
const monthLabel = computed(() => format(currentMonth.value, 'yyyy年M月'))

function prevMonth() {
  currentMonth.value = addMonths(currentMonth.value, -1)
}
function nextMonth() {
  currentMonth.value = addMonths(currentMonth.value, 1)
}
function goToday() {
  currentMonth.value = startOfMonth(new Date())
}

/* ---------- 分桶字段：三级回退（配置指向已删字段时同样回退）：
   1) config.calendar.dateFieldId 且字段仍存在
   2) 内置 due_date 字段（内置字段顺序 title/status/priority/assignee/start_date/due_date/description，
      "第一个 date 字段"会命中 start_date，故需先按名称点名 due_date）
   3) 第一个 date 字段 ---------- */
const dateFieldId = computed<string | null>(() => {
  const cfgId = props.config.calendar?.dateFieldId
  if (cfgId && props.fields.some((f) => f.id === cfgId)) return cfgId
  const dueDate = props.fields.find((f) => f.isBuiltin && f.name === 'due_date')
  if (dueDate) return dueDate.id
  return props.fields.find((f) => f.type === 'date')?.id ?? null
})

interface DayCell {
  /** 'yyyy-MM-dd'，同时是 drop 时写回的纯日期值 */
  key: string
  dayNum: number
  inMonth: boolean
  today: boolean
  tasks: Task[]
}

/**
 * 有过滤条件时，后端返回 = 任意层级命中任务 + 祖先链（表格层级上下文）。
 * 日历没有层级展示，只显示自身命中筛选的任务，排除仅作为上下文的祖先和未命中的子孙。
 */
const visibleTasks = computed<Task[]>(() => {
  const conditions = props.config.filters.conditions
  if (conditions.length === 0) return props.tasks
  return applyFilters(
    props.tasks,
    conditions,
    props.config.filters.conjunction,
    (id) => props.fields.find((f) => f.id === id),
  )
})

/* ---------- 月网格 + 按日期分桶 ---------- */
const weekRows = computed<DayCell[][]>(() => {
  const start = startOfWeek(startOfMonth(currentMonth.value), { weekStartsOn: 0 })
  const end = endOfWeek(endOfMonth(currentMonth.value), { weekStartsOn: 0 })
  const days = eachDayOfInterval({ start, end })

  const buckets = new Map<string, Task[]>()
  if (dateFieldId.value) {
    for (const task of visibleTasks.value) {
      // date 字段值是 ISO 字符串（'yyyy-MM-ddTHH:mm:ss+08:00' 或 'yyyy-MM-ddTHH:mm'），parseISO 均可解析；
      // format 按本地时区（本机 +08:00）取日历日，与"上海日历日"分桶口径一致
      const v = task.values[dateFieldId.value]
      if (typeof v !== 'string' || !v) continue
      const d = parseISO(v)
      if (isNaN(d.getTime())) continue
      const key = format(d, 'yyyy-MM-dd')
      const list = buckets.get(key)
      if (list) list.push(task)
      else buckets.set(key, [task])
    }
    for (const list of buckets.values()) {
      list.sort((a, b) => a.sort - b.sort)
    }
  }

  const rows: DayCell[][] = []
  for (let i = 0; i < days.length; i += 7) {
    rows.push(
      days.slice(i, i + 7).map((d) => {
        const key = format(d, 'yyyy-MM-dd')
        return {
          key,
          dayNum: getDate(d),
          inMonth: isSameMonth(d, currentMonth.value),
          today: isToday(d),
          tasks: buckets.get(key) ?? [],
        }
      }),
    )
  }
  return rows
})

/* ---------- chip 点击 → 任务详情 ---------- */
function openTask(taskId: string) {
  router.push(`/p/${props.projectId}/task/${taskId}`)
}

/* ---------- 拖拽改期：HTML5 原生 draggable，落点走 store 乐观更新（失败自动回滚） ---------- */
const draggingFromKey = ref<string | null>(null)
const dragOverKey = ref<string | null>(null)

function onDragStart(task: Task, fromKey: string, e: DragEvent) {
  draggingFromKey.value = fromKey
  if (e.dataTransfer) {
    // Firefox 需要 setData 才允许拖动
    e.dataTransfer.setData('text/plain', task.id)
    e.dataTransfer.effectAllowed = 'move'
  }
}

function onDragEnd() {
  draggingFromKey.value = null
  dragOverKey.value = null
}

async function onDrop(cell: DayCell, e: DragEvent) {
  const fromKey = draggingFromKey.value
  const taskId = e.dataTransfer?.getData('text/plain') || null
  draggingFromKey.value = null
  dragOverKey.value = null
  const fieldId = dateFieldId.value
  if (!fieldId || !taskId || fromKey === cell.key) return
  try {
    // 'yyyy-MM-dd' 纯日期串：后端 FieldValueCodec 对 ≤10 字符值按当天 00:00 解析
    await taskStore.setFieldValue(taskId, fieldId, cell.key)
  } catch {
    toastStore.error('改期失败')
  }
}
</script>

<template>
  <div class="flex h-full flex-col bg-[var(--bg-app)]">
    <!-- 无 date 字段：空态 -->
    <div v-if="!dateFieldId" class="min-h-0 flex-1">
      <EmptyState
        title="项目里没有日期字段"
        hint="先建一个日期字段，再给任务设截止日期。"
      />
    </div>

    <template v-else>
      <!-- 内嵌头部：月份导航 -->
      <div
        class="flex h-[46px] shrink-0 items-center gap-1 border-b border-[var(--border)] px-3"
        :style="{ background: 'var(--bg-toolbar)' }"
      >
        <button
          class="flex h-8 w-8 items-center justify-center rounded-[8px] text-[var(--text-muted)] transition-colors hover:bg-[var(--bg-hover)] hover:text-[var(--text)]"
          title="上一月"
          @click="prevMonth"
        >
          <ChevronLeft :size="15" />
        </button>
        <button
          class="flex h-8 w-8 items-center justify-center rounded-[8px] text-[var(--text-muted)] transition-colors hover:bg-[var(--bg-hover)] hover:text-[var(--text)]"
          title="下一月"
          @click="nextMonth"
        >
          <ChevronRight :size="15" />
        </button>
        <button
          class="ml-1 flex h-8 items-center rounded-[8px] border border-[var(--control-border)] bg-[var(--bg-surface)] px-3 text-[12px] text-[var(--text)] transition-all hover:border-[var(--border-strong)] hover:bg-[var(--bg-hover)]"
          @click="goToday"
        >
          今天
        </button>
        <span class="ml-2 text-[14px] font-semibold text-[var(--text-strong)]">
          {{ monthLabel }}
        </span>
      </div>

      <!-- 星期表头 -->
      <div class="grid shrink-0 grid-cols-7 bg-subtle border-b border-[var(--border)]">
        <div
          v-for="w in WEEKDAYS"
          :key="w"
          class="py-2.5 text-center text-xs font-medium text-muted"
        >
          {{ w }}
        </div>
      </div>

      <!-- 月网格：动态行数（5/6 行），格子高度固定 96px 不做密度联动 -->
      <div class="grid min-h-0 flex-1 auto-rows-fr overflow-y-auto">
        <div
          v-for="(row, ri) in weekRows"
          :key="ri"
          class="grid grid-cols-7"
          :class="ri > 0 ? 'border-t border-[var(--border)]' : ''"
        >
          <div
            v-for="cell in row"
            :key="cell.key"
            class="min-w-0 min-h-[104px] bg-surface border-r border-[var(--border)] p-1.5 transition-colors last:border-r-0"
            :class="dragOverKey === cell.key ? 'bg-[var(--accent-soft)] ring-1 ring-inset ring-[var(--accent)]' : ''"
            @dragover.prevent="dragOverKey = cell.key"
            @drop.prevent="onDrop(cell, $event)"
          >
            <div class="mb-1 px-0.5">
              <span
                class="tnum flex size-6 items-center justify-center rounded-full text-xs font-semibold"
                :class="cell.today
                  ? 'bg-[var(--accent)] font-semibold text-[var(--accent-contrast)]'
                  : cell.inMonth
                    ? 'text-[var(--text-muted)]'
                    : 'text-[var(--text-faint)] opacity-60'"
              >
                {{ cell.dayNum }}
              </span>
            </div>
            <div class="space-y-1">
              <button
                v-for="task in cell.tasks.slice(0, 3)"
                :key="task.id"
                 :title="task.title" class="flex h-6 w-full items-center gap-1 rounded-[5px] border-l-2 border-accent bg-accent-soft px-1.5 text-left text-[11px] text-[var(--text)] transition-colors hover:bg-[var(--bg-selected)]"
                draggable="true"
                @dragstart="onDragStart(task, cell.key, $event)"
                @dragend="onDragEnd"
                @click="openTask(task.id)"
              >
                <Repeat v-if="task.repeatRule" :size="10" class="shrink-0 text-[var(--text-faint)]" />
                <span class="truncate">{{ task.title }}</span>
              </button>
              <p v-if="cell.tasks.length > 3" class="px-1 text-[11px] text-[var(--text-faint)]">
                还有 {{ cell.tasks.length - 3 }} 条
              </p>
            </div>
          </div>
        </div>
      </div>
    </template>
  </div>
</template>
