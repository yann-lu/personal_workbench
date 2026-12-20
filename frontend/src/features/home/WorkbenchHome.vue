<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { AlertTriangle, Check, Inbox, Plus, RefreshCw, Timer } from 'lucide-vue-next'
import { fetchToday } from '@/entities/today/api'
import type { TodayTask } from '@/entities/today/types'
import { fetchTodayPlan, generatePlan } from '@/entities/plan/api'
import type { TodayPlanData } from '@/entities/plan/types'
import type { TagColor } from '@/shared/types'
import { taskApi } from '@/entities/task/api'
import { useInboxStore } from '@/entities/inbox/store'
import { useProjectStore } from '@/entities/project/store'
import { useUiStore } from '@/stores/ui'
import { useToastStore } from '@/shared/ui/toast-store'
import { workbenchApi, type Requirement, type Issue } from '@/entities/workbench/api'
import { getDesktopBridge, type LocalHit } from '@/shared/lib/desktop'
const inboxStore = useInboxStore()
const projectStore = useProjectStore()
const uiStore = useUiStore()
const toastStore = useToastStore()
const router = useRouter()
const bridge = getDesktopBridge()
const requirements = ref<Requirement[]>([])
const followUps = ref<Issue[]>([])
const recentNotes = ref<LocalHit[]>([])

async function openNote(id: string) {
  try { await bridge?.localOpen(id) }
  catch { toastStore.error('本地笔记已删除或授权已撤销') }
}

/** 最近未归档项目：空态的快捷入口 */
const recentProject = computed(() => {
  const recentId = uiStore.recent.find((id) => {
    const project = projectStore.getById(id)
    return project && !project.archived
  })
  return recentId ? projectStore.getById(recentId) : projectStore.active[0] ?? null
})

const ready = ref(false)
const overdue = ref<TodayTask[]>([])
const todayTasks = ref<TodayTask[]>([])
const completing = new Set<string>()
const doneIds = ref<string[]>([])

const dateLabel = new Intl.DateTimeFormat('zh-CN', {
  month: 'long',
  day: 'numeric',
  weekday: 'long',
}).format(new Date())

const hour = new Date().getHours()
const greeting =
  hour < 5 ? '夜深了' : hour < 11 ? '早上好' : hour < 13 ? '中午好' : hour < 18 ? '下午好' : '晚上好'

const remaining = computed(() => overdue.value.length + todayTasks.value.length)

/* ---------- 任务完成：乐观移除，失败插回 ---------- */

async function complete(task: TodayTask, list: TodayTask[]): Promise<void> {
  if (completing.has(task.id)) return
  completing.add(task.id)
  doneIds.value = [...doneIds.value, task.id]
  await new Promise((resolve) => window.setTimeout(resolve, 140))
  const index = list.findIndex((t) => t.id === task.id)
  if (index >= 0) list.splice(index, 1)
  try {
    await taskApi.setField(task.id, task.statusFieldId, task.doneOptionId)
    toastStore.success(`已完成「${task.title}」`)
  } catch {
    list.splice(Math.max(index, 0), 0, task)
    doneIds.value = doneIds.value.filter((id) => id !== task.id)
    toastStore.error('完成任务失败，请稍后重试')
  } finally {
    completing.delete(task.id)
  }
}

function openTask(task: TodayTask): void {
  void router.push(`/p/${task.projectId}/task/${task.id}`)
}

/* ---------- 今日计划（定时任务生成） ---------- */

const planReady = ref(false)
const plan = ref<TodayPlanData | null>(null)
const regenerating = ref(false)

const morningPlan = computed(() => plan.value?.morning ?? null)
const eveningPlan = computed(() => plan.value?.evening ?? null)
const planPicks = computed(() => morningPlan.value?.content.picks ?? [])
const planWork = computed(() => morningPlan.value?.content.work ?? null)
const planWip = computed(() => morningPlan.value?.content.wip ?? null)
const planFocus = computed(() => eveningPlan.value?.content.focus ?? null)
const planStatsLabel = computed(() =>
  (eveningPlan.value?.content.byProject ?? [])
    .map((s) => `${s.projectName} ${s.done}/${s.total}`)
    .join(' · '),
)

const planColors: TagColor[] = ['gray', 'red', 'orange', 'amber', 'green', 'teal', 'blue', 'purple']

/** 同 TodayPage dotColor：项目 store 颜色优先 → 按 id 哈希兜底 */
function planDotColor(projectId: string): string {
  const color = projectStore.getById(projectId)?.color
  if (color) return `var(--tag-${color}-dot)`
  return `var(--tag-${planColors[Number(projectId) % planColors.length]}-dot)`
}

/** '2026-10-12T09:00:33' → '09:00 生成' */
function planGeneratedAt(iso: string): string {
  return `${iso.slice(11, 16)} 生成`
}

function openPick(item: { taskId: string; projectId: string }): void {
  void router.push(`/p/${item.projectId}/task/${item.taskId}`)
}

async function regeneratePlan(): Promise<void> {
  if (regenerating.value) return
  regenerating.value = true
  try {
    await generatePlan('morning')
    plan.value = await fetchTodayPlan()
    toastStore.success('今日计划已重新生成')
  } catch {
    toastStore.error('重新生成失败，请稍后重试')
  } finally {
    regenerating.value = false
  }
}

/* ---------- 收件箱速记 ---------- */

const draft = ref('')
const capturing = ref(false)

async function capture(): Promise<void> {
  const title = draft.value.trim()
  if (!title || capturing.value) return
  capturing.value = true
  try {
    await inboxStore.capture(title)
    draft.value = ''
  } catch {
    toastStore.error('没记上，请稍后重试')
  } finally {
    capturing.value = false
  }
}

onMounted(async () => {
  workbenchApi.requirements().then((items) => { requirements.value = items.slice(0, 4) }).catch(() => {})
  workbenchApi.issues().then((items) => {
    followUps.value = items.filter((item) => item.status !== 'resolved').slice(0, 4)
  }).catch(() => {})
  bridge?.localRecent().then((items) => { recentNotes.value = items.slice(0, 4) }).catch(() => {})
  inboxStore.fetch().catch(() => {})
  fetchTodayPlan()
    .then((data) => {
      plan.value = data
    })
    .catch(() => {})
    .finally(() => {
      planReady.value = true
    })
  try {
    const data = await fetchToday()
    overdue.value = data.overdue
    todayTasks.value = data.today
  } catch {
    // 任务列表区域以失败态承接
  } finally {
    ready.value = true
  }
})
</script>

<template>
  <div class="h-full overflow-y-auto">
    <div class="anim-view mx-auto flex min-h-full max-w-[1000px] flex-col px-6 pt-10 pb-10 md:px-10">
      <!-- 问候 + 日期 -->
      <header class="mb-8" style="animation-delay: 0ms">
        <p class="text-[13px] font-medium text-[var(--text-muted)]">{{ greeting }}</p>
        <h1 class="mt-1 text-[26px] font-extrabold leading-tight tracking-tight text-[var(--text-strong)]">
          {{ dateLabel }}
        </h1>
      </header>

      <section class="mb-7 grid gap-3 md:grid-cols-3">
        <div class="rounded-xl border border-[var(--border)] p-4"><div class="mb-2 flex items-center justify-between"><h2 class="font-semibold">正在处理的需求</h2><button class="text-xs text-[var(--accent)]" @click="router.push('/requirements')">查看全部</button></div><button v-for="item in requirements" :key="item.taskId" class="mb-2 block w-full text-left text-sm hover:text-[var(--accent)]" @click="router.push(`/requirements/${item.taskId}`)"><strong>{{ item.title }}</strong><span class="block truncate text-xs text-[var(--text-muted)]">下一步：{{ item.nextStep || '待补充' }}</span></button><p v-if="!requirements.length" class="text-xs text-[var(--text-muted)]">暂无需求任务</p></div>
        <div class="rounded-xl border border-[var(--border)] p-4"><div class="mb-2 flex items-center justify-between"><h2 class="font-semibold">待跟进问题</h2><button class="text-xs text-[var(--accent)]" @click="router.push('/issues')">查看全部</button></div><button v-for="item in followUps" :key="item.id" class="mb-2 block w-full text-left text-sm hover:text-[var(--accent)]" @click="router.push('/issues')"><strong>{{ item.title }}</strong><span class="block truncate text-xs text-[var(--text-muted)]">下一步：{{ item.reviewAction || item.resolution || '继续排查' }}</span></button><p v-if="!followUps.length" class="text-xs text-[var(--text-muted)]">暂无待跟进问题</p></div>
        <div class="rounded-xl border border-[var(--border)] p-4"><div class="mb-2 flex items-center justify-between"><h2 class="font-semibold">最近本地笔记</h2><button class="text-xs text-[var(--accent)]" @click="router.push('/local-library')">目录管理</button></div><template v-if="bridge"><button v-for="item in recentNotes" :key="item.id" class="mb-2 block w-full truncate text-left text-sm hover:text-[var(--accent)]" @click="openNote(item.id)">{{ item.title }}</button><p v-if="!recentNotes.length" class="text-xs text-[var(--text-muted)]">尚无授权笔记</p></template><p v-else class="text-xs text-[var(--text-muted)]">本地资料仅在桌面端可检索</p></div>
      </section>

      <div class="grid min-h-0 flex-1 grid-cols-1 items-start gap-8 lg:grid-cols-[minmax(0,1fr)_296px]">
        <!-- 今日任务主列 -->
        <section class="min-w-0">
          <!-- 今日计划：定时任务 9:00/19:00 生成，缺失时后端懒生成 -->
          <section
            v-if="planReady && morningPlan"
            class="anim-view mb-6 rounded-[12px] bg-[var(--bg-subtle)] p-4"
          >
            <div class="mb-2.5 flex items-center gap-2">
              <h2 class="text-[12.5px] font-bold text-[var(--text-strong)]">今日计划</h2>
              <span class="text-[11.5px] text-[var(--text-faint)]">
                {{
                  morningPlan.content.weekend
                    ? '周末 · 只推非工作'
                    : `工作日 · 非工作 ${planPicks.length} 条`
                }}
              </span>
              <span class="ml-auto text-[11.5px] text-[var(--text-faint)]">
                {{ planGeneratedAt(morningPlan.generatedAt) }}
              </span>
              <button
                class="inline-flex items-center gap-1 text-[12px] font-medium text-[var(--accent)] hover:underline"
                @click="regeneratePlan"
              >
                <RefreshCw :size="12" :class="regenerating ? 'animate-spin' : ''" />
                重新生成
              </button>
            </div>

            <div
              v-for="pick in planPicks"
              :key="pick.taskId"
              class="-mx-2 flex h-9 cursor-pointer items-center gap-2.5 rounded-[8px] px-2 transition-colors duration-[var(--dur-micro)] hover:bg-[var(--bg-hover)]"
              @click="openPick(pick)"
            >
              <span
                class="h-1.5 w-1.5 shrink-0 rounded-full"
                :style="{ background: planDotColor(pick.projectId) }"
              />
              <span class="min-w-0 flex-1 truncate text-[13px] text-[var(--text-strong)]">
                {{ pick.title }}
              </span>
              <span
                class="shrink-0 rounded-full px-2 py-0.5 text-[11px] font-semibold"
                :class="
                  pick.reason === '主线'
                    ? 'bg-[var(--tag-green-soft)] text-[var(--tag-green-text)]'
                    : 'bg-[var(--tag-blue-soft)] text-[var(--tag-blue-text)]'
                "
              >
                {{ pick.reason }}
              </span>
            </div>

            <!-- 工作区：只有工作日出现，条数不固定、由用户自己维护 -->
            <div v-if="planWork" class="mt-2.5 border-t border-[var(--border)] pt-2.5">
              <div class="flex items-center gap-2">
                <span class="text-[12px] font-bold text-[var(--text-strong)]">工作区</span>
                <span class="text-[11.5px] text-[var(--text-faint)]">条数不固定，自己维护</span>
                <button
                  v-if="planWork.candidates.length > 0"
                  class="ml-auto text-[12px] font-medium text-[var(--accent)] hover:underline"
                  @click="router.push(`/p/${planWork.candidates[0]!.projectId}`)"
                >
                  去维护
                </button>
              </div>
              <p v-if="planWork.candidates.length > 0" class="mt-1 text-[12.5px] leading-relaxed text-[var(--text-muted)]">
                当前候选：{{ planWork.candidates.map((c) => c.title).join('、') }}
              </p>
              <p v-else class="mt-1 text-[12.5px] text-[var(--text-muted)]">{{ planWork.remindText }}</p>
            </div>

            <!-- WIP 超限提醒 -->
            <p
              v-if="planWip"
              class="mt-2.5 flex items-start gap-1.5 text-[12.5px] font-medium leading-relaxed text-[var(--tag-orange-text)]"
            >
              <AlertTriangle :size="13" class="mt-0.5 shrink-0" />
              <span>
                进行中 {{ planWip.count }} 条，超过 {{ planWip.limit }} 条上限：{{
                  planWip.tasks.map((t) => t.title).join('、')
                }}——建议把没动的降回待办
              </span>
            </p>

            <!-- 今晚聚焦（19:00 后生成） -->
            <div v-if="eveningPlan" class="mt-2.5 border-t border-[var(--border)] pt-2.5">
              <span class="text-[12px] font-bold text-[var(--text-strong)]">今晚聚焦</span>
              <p
                v-if="eveningPlan.content.allDone"
                class="mt-1 text-[12.5px] text-[var(--text-muted)]"
              >
                今日非工作任务已全部完成，晚上自由安排。
              </p>
              <button
                v-else-if="planFocus"
                class="mt-1 block max-w-full truncate text-left text-[13px] font-medium text-[var(--text-strong)] hover:text-[var(--accent)]"
                @click="openPick(planFocus)"
              >
                {{ planFocus.title }}
              </button>
              <p v-if="planStatsLabel" class="mt-1 text-[11.5px] text-[var(--text-faint)]">
                今日到期 {{ planStatsLabel }}
              </p>
            </div>
          </section>

          <template v-if="!ready">
            <div class="space-y-0" aria-hidden="true">
              <div v-for="i in 5" :key="i" class="h-12 animate-pulse border-b border-[var(--border)]" />
            </div>
          </template>

          <template v-else>
            <div v-if="overdue.length > 0" class="flex items-center gap-2 pb-2 text-[12px] font-bold">
              <span class="text-[var(--danger)]">逾期</span>
              <span class="tnum font-semibold text-[var(--danger)]">{{ overdue.length }}</span>
            </div>
            <TransitionGroup name="task-row" tag="div">
              <div
                v-for="task in overdue"
                :key="`o-${task.id}`"
                class="group -mx-3 flex h-12 items-center gap-3 rounded-[8px] px-3 transition-colors duration-[var(--dur-micro)] hover:bg-[var(--bg-hover)]"
              >
                <button
                  class="flex h-5 w-5 shrink-0 items-center justify-center rounded-full border-[1.5px] transition-colors duration-[var(--dur-micro)]"
                  :class="doneIds.includes(task.id) ? 'border-[var(--accent)] bg-[var(--accent)] text-[var(--accent-contrast)]' : 'border-[var(--border-strong)] text-transparent hover:border-[var(--accent)] hover:text-[var(--accent)]'"
                  title="标记完成"
                  @click="complete(task, overdue)"
                >
                  <Check :size="11" :stroke-width="3" :class="doneIds.includes(task.id) ? 'check-pop' : ''" />
                </button>
                <button class="min-w-0 flex-1 truncate text-left text-[13.5px] text-[var(--text-strong)]" @click="openTask(task)">
                  {{ task.title }}
                </button>
                <span class="shrink-0 rounded-full bg-[var(--tag-red-soft)] px-2 py-0.5 text-[11.5px] font-semibold text-[var(--tag-red-text)]">逾期</span>
              </div>
            </TransitionGroup>

            <div v-if="todayTasks.length > 0" class="flex items-center gap-2 pb-2 text-[12px] font-bold" :class="overdue.length > 0 ? 'pt-5' : ''">
              <span class="text-[var(--text-strong)]">今日</span>
              <span class="tnum font-semibold text-[var(--text-muted)]">{{ todayTasks.length }}</span>
            </div>
            <TransitionGroup v-if="todayTasks.length > 0" name="task-row" tag="div">
              <div
                v-for="task in todayTasks"
                :key="`t-${task.id}`"
                class="group -mx-3 flex h-12 items-center gap-3 rounded-[8px] px-3 transition-colors duration-[var(--dur-micro)] hover:bg-[var(--bg-hover)]"
              >
                <button
                  class="flex h-5 w-5 shrink-0 items-center justify-center rounded-full border-[1.5px] transition-colors duration-[var(--dur-micro)]"
                  :class="doneIds.includes(task.id) ? 'border-[var(--accent)] bg-[var(--accent)] text-[var(--accent-contrast)]' : 'border-[var(--border-strong)] text-transparent hover:border-[var(--accent)] hover:text-[var(--accent)]'"
                  title="标记完成"
                  @click="complete(task, todayTasks)"
                >
                  <Check :size="11" :stroke-width="3" :class="doneIds.includes(task.id) ? 'check-pop' : ''" />
                </button>
                <button class="min-w-0 flex-1 truncate text-left text-[13.5px] text-[var(--text-strong)]" @click="openTask(task)">
                  {{ task.title }}
                </button>
                <span class="shrink-0 text-[12px] text-[var(--text-faint)]">今天</span>
              </div>
            </TransitionGroup>

            <div
              v-if="remaining === 0"
              class="mt-1 rounded-[12px] border border-dashed border-[var(--border-strong)] px-5 py-7"
            >
              <p class="text-[14.5px] font-semibold text-[var(--text-strong)]">今天没有到期的任务</p>
              <p class="mt-1 text-[13px] leading-relaxed text-[var(--text-muted)]">
                去收件箱整理随手记，或继续推进手头的项目。
              </p>
              <div class="mt-4 flex flex-wrap gap-2">
                <button
                  class="inline-flex h-8 items-center gap-1.5 rounded-[8px] bg-[var(--accent)] px-3 text-[12.5px] font-semibold text-[var(--accent-contrast)] transition-all duration-[var(--dur-micro)] ease-[var(--ease-micro)] hover:bg-[var(--accent-hover)] active:scale-[0.98]"
                  @click="router.push('/inbox')"
                >
                  <Inbox :size="14" />
                  打开收件箱
                </button>
                <button
                  v-if="recentProject"
                  class="inline-flex h-8 items-center gap-1.5 rounded-[8px] border border-[var(--control-border)] bg-[var(--bg-surface)] px-3 text-[12.5px] font-medium text-[var(--text)] transition-colors duration-[var(--dur-micro)] hover:border-[var(--border-strong)] hover:bg-[var(--bg-hover)]"
                  @click="router.push(`/p/${recentProject.id}`)"
                >
                  <Timer :size="14" class="text-[var(--text-muted)]" />
                  继续「{{ recentProject.name }}」
                </button>
              </div>
            </div>
          </template>
        </section>

        <!-- 右栏速览：tinted 卡片制造层次 -->
        <aside class="flex min-w-0 flex-col gap-4">
          <section class="rounded-[12px] bg-[var(--bg-subtle)] p-4">
            <div class="mb-2 flex items-center">
              <h2 class="text-[12.5px] font-bold text-[var(--text-strong)]">收件箱</h2>
              <span
                v-if="inboxStore.count > 0"
                class="tnum ml-1.5 text-[11.5px] font-semibold text-[var(--text-faint)]"
              >{{ inboxStore.count }}</span>
              <button class="ml-auto text-[12px] font-medium text-[var(--accent)] hover:underline" @click="router.push('/inbox')">
                全部
              </button>
            </div>
            <p v-for="item in inboxStore.items.slice(0, 4)" :key="item.id" class="truncate py-1 text-[13px] text-[var(--text)]">
              {{ item.title }}
            </p>
            <div class="mt-2 flex items-center gap-2">
              <Plus :size="13" class="shrink-0 text-[var(--text-faint)]" />
              <input
                v-model="draft"
                class="h-7 w-full border-b border-[var(--border-strong)] bg-transparent text-[13px] outline-none transition-colors placeholder:text-[var(--text-faint)] focus:border-[var(--accent)]"
                placeholder="速记一条，回车保存"
                @keydown.enter="capture"
              />
            </div>
          </section>
        </aside>
      </div>
    </div>
  </div>
</template>
