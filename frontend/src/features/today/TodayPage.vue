<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Check } from 'lucide-vue-next'
import { fetchToday } from '@/entities/today/api'
import { useTodayStore } from '@/entities/today/store'
import type { TodayTask } from '@/entities/today/types'
import { taskApi } from '@/entities/task/api'
import { useProjectStore } from '@/entities/project/store'
import EmptyState from '@/shared/ui/EmptyState.vue'
import Skeleton from '@/shared/ui/Skeleton.vue'
import { useToastStore } from '@/shared/ui/toast-store'
import type { TagColor } from '@/shared/types'

const router = useRouter()
const projectStore = useProjectStore()
const todayStore = useTodayStore()
const toastStore = useToastStore()

const ready = ref(false)
const failed = ref(false)
const overdue = ref<TodayTask[]>([])
const today = ref<TodayTask[]>([])

/** 完成请求进行中的任务 id：防重复点击（乐观移除后行即消失，仅兜底并发） */
const completing = new Set<string>()
const doneIds = ref<string[]>([])

const dateLabel = new Intl.DateTimeFormat('zh-CN', {
  month: 'long',
  day: 'numeric',
  weekday: 'long',
}).format(new Date())

interface TodaySection {
  key: 'overdue' | 'today'
  label: string
  /** 逾期节：标题行计数用 var(--danger)，日期列显示实际日期 */
  danger: boolean
  items: TodayTask[]
}

/** 逾期节有内容才显示；今日节始终显示（空时给提示行） */
const sections = computed<TodaySection[]>(() => {
  const list: TodaySection[] = []
  if (overdue.value.length > 0) {
    list.push({ key: 'overdue', label: '逾期', danger: true, items: overdue.value })
  }
  list.push({ key: 'today', label: '今日', danger: false, items: today.value })
  return list
})

async function load(): Promise<void> {
  failed.value = false
  try {
    const data = await fetchToday()
    overdue.value = data.overdue
    today.value = data.today
    todayStore.setData(data)
  } catch {
    failed.value = true
  } finally {
    ready.value = true
  }
}

/** 完成成功后的静默刷新：重复任务会派生下一期（spawnedTaskId 无需特判），统一以服务端最新列表为准 */
async function refresh(): Promise<void> {
  try {
    const data = await fetchToday()
    overdue.value = data.overdue
    today.value = data.today
    todayStore.setData(data)
  } catch {
    // 保留当前乐观视图；下次进入页面会重新拉取
  }
}

/** 行内完成：乐观移除 → POST status=o3 → toast；失败插回原位 + toast */
async function complete(task: TodayTask, section: 'overdue' | 'today'): Promise<void> {
  if (completing.has(task.id)) return
  completing.add(task.id)
  doneIds.value = [...doneIds.value, task.id]
  await new Promise((resolve) => window.setTimeout(resolve, 140))
  const list = section === 'overdue' ? overdue.value : today.value
  const index = list.findIndex((t) => t.id === task.id)
  if (index >= 0) list.splice(index, 1)
  try {
    await taskApi.setField(task.id, task.statusFieldId, task.doneOptionId)
    toastStore.success(`已完成「${task.title}」`)
    void refresh()
  } catch {
    const current = section === 'overdue' ? overdue.value : today.value
    current.splice(Math.min(index < 0 ? 0 : index, current.length), 0, task)
    doneIds.value = doneIds.value.filter((id) => id !== task.id)
    toastStore.error('完成任务失败，请稍后重试')
  } finally {
    completing.delete(task.id)
  }
}

/* ---------- 展示辅助 ---------- */

const projectColors: TagColor[] = ['gray', 'red', 'orange', 'amber', 'green', 'teal', 'blue', 'purple']

/** 色点取色：项目 store 当前颜色优先 → 接口快照 projectColor → 按 id 哈希兜底（同 Sidebar projectSwatch） */
function dotColor(task: TodayTask): string {
  const color = projectStore.getById(task.projectId)?.color ?? task.projectColor
  if (color) return `var(--tag-${color}-dot)`
  return `var(--tag-${projectColors[Number(task.projectId) % projectColors.length]}-dot)`
}

/** 项目名从 project store 取；取不到只显示色点 */
function projectName(task: TodayTask): string | null {
  return projectStore.getById(task.projectId)?.name ?? null
}

/** 逾期行实际日期文案：'2026-09-28T…' → '9月28日'（纯字符串解析，避免时区偏移） */
function formatDueDate(dueDate: string): string {
  const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(dueDate)
  return m ? `${Number(m[2])}月${Number(m[3])}日` : dueDate
}

function openTask(task: TodayTask): void {
  void router.push(`/p/${task.projectId}/task/${task.id}`)
}

function goInbox(): void {
  void router.push('/inbox')
}

onMounted(() => {
  void load()
  // 项目名/色点消费 project store；失败静默（只影响名称展示，色点有快照兜底）
  if (!projectStore.loaded) projectStore.load().catch(() => {})
})
</script>

<template>
  <div class="h-full overflow-y-auto">
    <div class="anim-view w-full px-8 pt-10 pb-10">
      <header class="mb-6">
        <h1 class="text-[22px] font-bold tracking-tight text-[var(--text-strong)]">今日</h1>
        <p class="mt-1 text-[12.5px] text-[var(--text-muted)]">{{ dateLabel }}</p>
      </header>

      <!-- 加载态：行轮廓骨架 -->
      <div v-if="!ready" aria-hidden="true">
        <div v-for="i in 4" :key="i" class="flex h-12 items-center gap-3 border-b border-[var(--border)]">
          <Skeleton height="18px" width="18px" radius="50%" />
          <Skeleton height="12px" :width="`${52 + i * 7}%`" radius="5px" />
        </div>
      </div>

      <div v-else-if="failed">
        <EmptyState title="今日任务加载失败" hint="请检查网络后重试。" cta="重试" @action="load()" />
      </div>

      <template v-else>
        <section v-for="section in sections" :key="section.key" class="mb-7 last:mb-0">
          <h2 class="mb-1 flex items-center gap-2 text-[12px] font-bold text-[var(--text-muted)]">
            {{ section.label }}
            <span
              class="tnum"
              :class="section.danger ? 'text-[var(--danger)]' : 'text-[var(--text-faint)]'"
            >{{ section.items.length }}</span>
          </h2>

          <template v-if="section.items.length > 0">
            <TransitionGroup name="task-row" tag="div">
            <div
              v-for="task in section.items"
              :key="task.id"
              class="group -mx-2 flex h-12 items-center gap-3 rounded-[8px] px-2 transition-colors duration-[var(--dur-micro)] hover:bg-[var(--bg-hover)]"
            >
              <button
                type="button"
                class="flex h-5 w-5 shrink-0 items-center justify-center rounded-full border-[1.5px] transition-colors duration-[var(--dur-micro)]"
                :class="doneIds.includes(task.id) ? 'border-[var(--accent)] bg-[var(--accent)] text-[var(--accent-contrast)]' : 'border-[var(--border-strong)] text-transparent hover:border-[var(--accent)] hover:text-[var(--accent)]'"
                :aria-label="`完成「${task.title}」`"
                title="标记完成"
                @click="complete(task, section.key)"
              >
                <Check :size="11" :stroke-width="3" :class="doneIds.includes(task.id) ? 'check-pop' : ''" />
              </button>
              <button
                type="button"
                class="min-w-0 flex-1 truncate text-left text-[13.5px] text-[var(--text)] transition-colors duration-[var(--dur-micro)] hover:text-[var(--text-strong)]"
                @click="openTask(task)"
              >{{ task.title }}</button>
              <span
                class="h-2 w-2 shrink-0 rounded-full"
                :style="{ background: dotColor(task) }"
                aria-hidden="true"
              />
              <span
                v-if="projectName(task)"
                class="max-w-[140px] shrink-0 truncate text-[12px] text-[var(--text-muted)]"
              >{{ projectName(task) }}</span>
              <span
                class="w-[52px] shrink-0 text-right text-[12px] tnum"
                :class="section.danger ? 'text-[var(--danger)]' : 'text-[var(--text-faint)]'"
              >{{ section.danger ? formatDueDate(task.dueDate) : '今天' }}</span>
            </div>
            </TransitionGroup>
          </template>

          <p v-else class="flex h-12 items-center gap-2 text-[13px] text-[var(--text-faint)]">
            设了截止日期的任务会出现在这里
            <button type="button" class="text-[var(--accent)] hover:underline" @click="goInbox">去收件箱</button>
          </p>
        </section>
      </template>
    </div>
  </div>
</template>
