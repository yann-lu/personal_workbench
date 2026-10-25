<script setup lang="ts">
import { computed, ref } from 'vue'
import { Check, ListTodo, X } from 'lucide-vue-next'
import Popover from '@/shared/ui/Popover.vue'
import Input from '@/shared/ui/Input.vue'
import { useTaskStore } from '@/entities/task/store'
import { usePomodoroStore } from '@/stores/pomodoro'

const taskStore = useTaskStore()
const pomodoroStore = usePomodoroStore()

const open = ref(false)
const query = ref('')

// taskStore 中当前已加载的全部任务（按项目分组存储，这里拍平供搜索）
const allTasks = computed(() => Object.values(taskStore.tasksByProject).flat())

const filtered = computed(() => {
  const q = query.value.trim().toLowerCase()
  const matched = q
    ? allTasks.value.filter((t) => t.title.toLowerCase().includes(q))
    : allTasks.value
  return matched.slice(0, 80)
})

// 关联任务名：任务已从 store 移除时显示兜底文案
const linkedTitle = computed(() => {
  const id = pomodoroStore.linkedTaskId
  if (!id) return ''
  return taskStore.getTask(id)?.title ?? '已删除任务'
})

// 仅 idle 阶段可更改关联；会话进行中只读展示
const editable = computed(() => pomodoroStore.phase === 'idle')

function select(taskId: string): void {
  pomodoroStore.linkedTaskId = taskId
  query.value = ''
  open.value = false
}

function clearLink(): void {
  pomodoroStore.linkedTaskId = null
}
</script>

<template>
  <!-- 会话进行中：只读展示当前关联任务 -->
  <div
    v-if="!editable"
    class="flex h-8 items-center justify-center gap-1.5 text-[12px] text-[var(--text-muted)]"
  >
    <ListTodo :size="14" class="shrink-0 text-[var(--text-faint)]" />
    <span v-if="pomodoroStore.linkedTaskId" class="max-w-[260px] truncate">{{ linkedTitle }}</span>
    <span v-else>未关联任务</span>
  </div>

  <!-- 空闲：Popover 搜索选择 / 清除关联 -->
  <Popover v-else :open="open" placement="bottom-start" :width="300" @close="open = false">
    <template #trigger>
      <button
        class="inline-flex h-8 max-w-[280px] items-center gap-1.5 rounded-[8px] border border-[var(--control-border)] bg-[var(--bg-surface)] px-3 text-[12px] text-[var(--text-muted)] transition-colors duration-[var(--dur-micro)] ease-[var(--ease-micro)] hover:border-[var(--border-strong)] hover:text-[var(--text)]"
        @click="open = !open"
      >
        <ListTodo :size="14" class="shrink-0 text-[var(--text-faint)]" />
        <span class="truncate">
          {{ pomodoroStore.linkedTaskId ? linkedTitle : '关联任务（可选）' }}
        </span>
        <X
          v-if="pomodoroStore.linkedTaskId"
          :size="13"
          class="shrink-0 rounded-[8px] p-0.5 hover:bg-[var(--bg-hover)] hover:text-[var(--text)]"
          @click.stop="clearLink"
        />
      </button>
    </template>
    <div class="flex flex-col gap-1.5">
      <div class="px-1 pt-1">
        <Input v-model="query" placeholder="搜索任务…" />
      </div>
      <div class="max-h-[240px] overflow-y-auto">
        <button
          v-for="task in filtered"
          :key="task.id"
          class="flex w-full items-center gap-2 rounded-[8px] px-2 py-1.5 text-left text-[13px] text-[var(--text)] transition-colors duration-[var(--dur-micro)] hover:bg-[var(--bg-hover)]"
          @click="select(task.id)"
        >
          <span class="min-w-0 flex-1 truncate">{{ task.title }}</span>
          <Check
            v-if="task.id === pomodoroStore.linkedTaskId"
            :size="14"
            class="shrink-0 text-[var(--accent)]"
          />
        </button>
        <p
          v-if="!filtered.length"
          class="px-2 py-5 text-center text-[12px] text-[var(--text-faint)]"
        >
          {{ allTasks.length ? '没有匹配的任务' : '暂无任务，先到项目中创建' }}
        </p>
      </div>
    </div>
  </Popover>
</template>
