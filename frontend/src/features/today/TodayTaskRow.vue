<script setup lang="ts">
import { computed } from 'vue'
import {
  Check,
  Clock3,
  FolderPlus,
  MoreHorizontal,
  Pencil,
  StickyNote,
} from 'lucide-vue-next'
import type { StandaloneTask } from '@/entities/today/types'
import type { UnifiedTaskRow } from './today-rows'

const props = defineProps<{
  row: UnifiedTaskRow
  busy: boolean
  menuOpen: boolean
}>()

const emit = defineEmits<{
  toggle: [row: UnifiedTaskRow]
  open: [row: UnifiedTaskRow]
  edit: [task: StandaloneTask]
  toggleMenu: [key: string]
  reschedule: [task: StandaloneTask, date: string | null]
  convert: [task: StandaloneTask]
}>()

const categoryLabels: Record<Exclude<UnifiedTaskRow['category'], ''>, string> = {
  followup: '跟进',
  test: '测试',
  temp: '临时',
}

function localDate(date: Date): string {
  const y = date.getFullYear()
  const m = String(date.getMonth() + 1).padStart(2, '0')
  const d = String(date.getDate()).padStart(2, '0')
  return `${y}-${m}-${d}`
}

const todayText = computed(() => localDate(new Date()))
const tomorrowText = computed(() => {
  const date = new Date()
  date.setDate(date.getDate() + 1)
  return localDate(date)
})

function reschedule(task: StandaloneTask, date: string | null): void {
  emit('reschedule', task, date)
}
</script>

<template>
  <div
    class="task-row"
    :class="{ overdue: row.overdue, completed: row.completed, 'menu-open': menuOpen }"
  >
    <button
      type="button"
      class="check-button"
      :class="{ checked: row.completed }"
      :disabled="busy"
      :aria-label="row.completed ? `撤销完成「${row.title}」` : `完成「${row.title}」`"
      :title="row.completed ? '撤销完成' : '标记完成'"
      @click="emit('toggle', row)"
    >
      <Check :size="12" :stroke-width="3" />
    </button>

    <div class="task-content">
      <button
        type="button"
        class="task-title"
        :class="{ completedTitle: row.completed }"
        @click="emit('open', row)"
      >
        {{ row.title }}
      </button>
      <div class="task-meta">
        <span v-if="row.category" class="meta-chip category-chip">
          {{ categoryLabels[row.category] }}
        </span>
        <span class="meta-chip source-chip" :class="`source-${row.source}`">
          <StickyNote v-if="row.source === 'standalone'" :size="11" />
          <Clock3 v-else :size="11" />
          {{ row.source === 'standalone' ? '独立任务' : `项目 · ${row.projectName}` }}
        </span>
        <span class="meta-chip date-chip" :class="{ danger: row.overdue }">
          {{ row.dateLabel }}
        </span>
      </div>
    </div>

    <button
      v-if="row.completed"
      type="button"
      class="undo-action"
      :disabled="busy"
      @click="emit('toggle', row)"
    >
      撤销
    </button>
    <div v-else-if="row.standalone" class="row-actions" @click.stop>
      <button
        type="button"
        class="icon-action"
        :aria-label="`编辑「${row.title}」`"
        title="编辑或改期"
        @click="emit('edit', row.standalone)"
      >
        <Pencil :size="14" />
      </button>
      <button
        type="button"
        class="icon-action"
        :aria-label="`安排「${row.title}」`"
        :aria-expanded="menuOpen"
        title="改期、设为未安排或关联项目"
        @click="emit('toggleMenu', row.key)"
      >
        <MoreHorizontal :size="16" />
      </button>
      <div v-if="menuOpen" class="row-menu" role="menu">
        <button type="button" role="menuitem" @click="emit('edit', row.standalone)">
          <Pencil :size="13" />编辑 / 指定日期
        </button>
        <button
          v-if="row.standalone.scheduledDate !== todayText"
          type="button"
          role="menuitem"
          @click="reschedule(row.standalone, todayText)"
        >
          <Clock3 :size="13" />改到今天
        </button>
        <button
          type="button"
          role="menuitem"
          @click="reschedule(row.standalone, tomorrowText)"
        >
          <Clock3 :size="13" />改到明天
        </button>
        <button type="button" role="menuitem" @click="reschedule(row.standalone, null)">
          <StickyNote :size="13" />设为未安排
        </button>
        <button type="button" role="menuitem" @click="emit('convert', row.standalone)">
          <FolderPlus :size="13" />关联到项目
        </button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.task-row {
  position: relative;
  display: flex;
  min-width: 0;
  align-items: center;
  gap: 10px;
  min-height: 52px;
  padding: 7px 0;
  border-bottom: 1px solid var(--border);
}
.task-row:last-child {
  border-bottom: 0;
}
.task-row.overdue .task-title {
  color: var(--text-strong);
}
.check-button {
  display: grid;
  width: 19px;
  height: 19px;
  flex: none;
  place-items: center;
  border: 1.5px solid var(--border-strong);
  border-radius: 50%;
  background: transparent;
  color: transparent;
  transition: border-color 120ms ease, background-color 120ms ease, color 120ms ease;
}
.check-button:hover:not(:disabled) {
  border-color: var(--accent);
  color: var(--accent);
}
.check-button.checked {
  border-color: var(--accent);
  background: var(--accent);
  color: var(--accent-contrast);
}
.check-button:disabled,
.undo-action:disabled {
  cursor: wait;
  opacity: 0.55;
}
.task-content {
  min-width: 0;
  flex: 1;
}
.task-title {
  display: block;
  max-width: 100%;
  overflow: hidden;
  color: var(--text-strong);
  font-size: 13px;
  font-weight: 600;
  line-height: 1.4;
  text-align: left;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.task-title:hover {
  color: var(--accent);
}
.task-title.completedTitle {
  color: var(--text-muted);
  text-decoration: line-through;
}
.task-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 5px;
  margin-top: 3px;
}
.meta-chip {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  padding: 1px 6px;
  border-radius: 5px;
  background: var(--bg-subtle);
  color: var(--text-muted);
  font-size: 10.5px;
  line-height: 1.5;
  white-space: nowrap;
}
.category-chip {
  background: var(--accent-soft);
  color: var(--accent);
  font-weight: 600;
}
.source-standalone {
  color: var(--text);
}
.date-chip.danger {
  background: var(--tag-red-soft);
  color: var(--tag-red-text);
}
.row-actions {
  position: relative;
  display: flex;
  flex: none;
  align-items: center;
  gap: 3px;
}
.icon-action {
  display: grid;
  width: 28px;
  height: 28px;
  place-items: center;
  border-radius: 7px;
  color: var(--text-muted);
}
.icon-action:hover,
.icon-action[aria-expanded="true"] {
  background: var(--bg-subtle);
  color: var(--text-strong);
}
.row-menu {
  position: absolute;
  z-index: 25;
  top: calc(100% - 1px);
  right: 0;
  display: grid;
  width: 176px;
  padding: 5px;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: var(--bg-surface);
  box-shadow: var(--shadow-pop);
}
.row-menu button {
  display: flex;
  align-items: center;
  gap: 7px;
  min-height: 31px;
  padding: 0 7px;
  border-radius: 6px;
  color: var(--text);
  font-size: 11.5px;
  text-align: left;
  white-space: nowrap;
}
.row-menu button:hover {
  background: var(--bg-hover);
  color: var(--text-strong);
}
.undo-action {
  flex: none;
  padding: 4px 8px;
  border: 1px solid var(--border);
  border-radius: 7px;
  color: var(--text-muted);
  font-size: 11px;
  font-weight: 600;
}
.undo-action:hover {
  border-color: var(--border-strong);
  color: var(--text-strong);
}
@media (max-width: 560px) {
  .task-row {
    align-items: flex-start;
    padding: 9px 0;
  }
  .check-button {
    margin-top: 1px;
  }
  .task-title {
    white-space: normal;
  }
  .row-actions {
    align-self: flex-start;
  }
  .row-menu {
    max-width: calc(100vw - 44px);
  }
}
</style>
