<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { AlertTriangle, Check, Inbox, Plus, RefreshCw, Folder, CalendarDays, BookOpen, ArrowRight, ClipboardList, Bug, CircleCheck, ListChecks, CornerDownLeft } from 'lucide-vue-next'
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
import Landscape from '@/shared/ui/Landscape.vue'
import Skeleton from '@/shared/ui/Skeleton.vue'
import { useSessionStore } from '@/stores/session'

const session = useSessionStore()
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

const failed = ref(false)
const loading = ref(false)
async function load() {
  if (loading.value) return
  loading.value = true
  failed.value = false
  const results = await Promise.allSettled([
    workbenchApi.requirements().then(items => { requirements.value = items.slice(0, 4) }),
    workbenchApi.issues().then(items => { followUps.value = items.filter(item => item.status !== 'resolved').slice(0, 4) }),
    bridge?.localRecent().then(items => { recentNotes.value = items.slice(0, 4) }),
    inboxStore.fetch(),
    fetchTodayPlan().then(data => { plan.value = data }),
    fetchToday().then(data => {
      overdue.value = data.overdue
      todayTasks.value = data.today
    }),
  ])
  failed.value = results.some(result => result.status === 'rejected')
  loading.value = false
}

onMounted(load)
</script>

<template>
  <div class="h-full overflow-y-auto">
    <div class="page anim-view">
      <header class="welcome relative isolate flex min-h-[160px] flex-col justify-center overflow-hidden rounded-2xl bg-[var(--sky)] px-7 sm:px-9">
        <Landscape class="absolute right-0 bottom-0 -z-10 h-full max-w-[66%] max-sm:opacity-35"/>
        <div class="mb-2 flex items-center gap-2 text-[13px] font-medium text-muted">
          <CalendarDays :size="15" />{{ dateLabel }}
        </div>
        <h1 class="truncate sm:max-w-[48%]">{{ greeting }}，{{ session.user?.nickname || session.user?.username }}</h1>
        <div class="mt-3 flex flex-wrap gap-4 text-[13px]">
          <button class="hover:underline" @click="router.push('/today')">到期与逾期 <b>{{ loading || failed ? '—' : remaining }}</b></button>
          <button class="hover:underline" @click="router.push('/inbox')">待整理 <b>{{ inboxStore.loaded ? inboxStore.count : '—' }}</b></button>
        </div>
      </header>
      <div v-if="loading" class="panel space-y-6" role="status" aria-label="加载工作台">
        <Skeleton v-for="i in 5" :key="i" :width="i % 2 ? '70%' : '90%'" />
      </div>
      <template v-else>
        <p v-if="failed" role="alert" class="mb-4">部分信息未能加载，当前内容可能不完整。<button @click="load">重试</button></p>
        <div class="grid items-start gap-5 lg:grid-cols-[minmax(0,1.65fr)_minmax(275px,1fr)]">
          <div class="grid min-w-0 gap-5">
            <section class="panel">
              <div class="section-title">
                <ListChecks :size="20"/><h2>今日任务</h2>
                <button @click="router.push('/today')">全部任务 <ArrowRight :size="14"/></button>
              </div>
              <div v-if="!remaining && !failed" class="mb-4 flex flex-wrap items-center gap-3 rounded-xl bg-app p-4">
                <CircleCheck class="text-accent" :size="24"/>
                <div class="flex-1 basis-44">
                  <h3 class="text-sm font-semibold">今天没有到期的任务</h3>
                  <p class="mt-1 text-xs text-muted">可以继续推进项目，或整理收件箱。</p>
                </div>
                <button v-if="recentProject" class="max-w-full truncate rounded-lg bg-accent px-3 py-2 text-[13px] font-medium text-accent-contrast hover:bg-accent-hover"
                  @click="router.push('/p/' + recentProject.id)">继续「{{ recentProject.name }}」</button>
              </div>
              <template v-for="list in [overdue, todayTasks]" :key="list === overdue ? 'late' : 'today'">
                <TransitionGroup name="task-row" tag="div">
                  <div v-for="task in list" :key="task.id" class="flex h-12 items-center gap-3 border-t border-line">
                    <button class="flex size-5 shrink-0 items-center justify-center rounded-full border border-line-strong text-transparent hover:border-accent hover:text-accent"
                      title="标记完成" :aria-label="'完成 ' + task.title" @click="complete(task, list)">
                      <Check :size="11" :stroke-width="3" :class="doneIds.includes(task.id) ? 'check-pop text-accent' : ''" />
                    </button>
                    <button class="min-w-0 flex-1 truncate text-left hover:text-accent" :title="task.title" @click="openTask(task)">{{ task.title }}</button>
                    <span class="text-xs" :class="list === overdue ? 'text-danger' : 'text-muted'">{{ list === overdue ? '逾期' : '今天' }}</span>
                  </div>
                </TransitionGroup>
              </template>
              <div class="flex flex-wrap items-center gap-2 border-t border-line pt-4">
                <h3>今日计划</h3>
                <span v-if="morningPlan" class="text-xs text-muted">
                  {{ morningPlan.content.weekend ? '周末' : '工作日' }} · {{ planPicks.length }} 条 · {{ planGeneratedAt(morningPlan.generatedAt) }}
                </span>
                <button class="more-link" :disabled="regenerating" @click="regeneratePlan">
                  <RefreshCw :size="14" :class="{ 'animate-spin': regenerating }" />{{ morningPlan ? '重新生成' : '生成计划' }}
                </button>
              </div>
            <button
              v-for="pick in planPicks"
              :key="pick.taskId"
              class="w-full text-left flex h-10 cursor-pointer items-center gap-2.5 rounded-[8px] px-2 transition-colors duration-[var(--dur-micro)] hover:bg-[var(--bg-hover)]"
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
            </button>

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

            <!-- 晚间回顾（19:00 后生成） -->
            <div v-if="eveningPlan" class="mt-2.5 border-t border-[var(--border)] pt-2.5">
              <span class="text-[12px] font-bold text-[var(--text-strong)]">晚间回顾</span>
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
            <section class="panel">
              <div class="section-title">
                <Bug :size="18" style="color:var(--tag-orange-solid)" /><h2>待跟进问题</h2>
                <button @click="router.push('/issues')">查看全部 <ArrowRight :size="14" /></button>
              </div>
              <button v-for="item in followUps" :key="item.id" class="summary-row" @click="router.push('/issues')">
                <strong>{{ item.title }}</strong>
                <span>{{ item.systemName || '未分类' }} · 下一步 {{ item.reviewAction || item.resolution || '继续排查' }}</span>
              </button>
              <p v-if="!followUps.length && !failed" class="text-[13px] text-muted">暂无待跟进问题</p>
            </section>
            <section class="panel">
              <div class="section-title">
                <ClipboardList :size="18" style="color:var(--tag-blue-solid)" /><h2>近期需求</h2>
                <button @click="router.push('/requirements')">查看全部 <ArrowRight :size="14" /></button>
              </div>
              <button v-for="item in requirements" :key="item.taskId" class="summary-row" @click="router.push('/requirements/' + item.taskId)">
                <strong>{{ item.title }}</strong>
                <span>下一步 {{ item.nextStep || '待补充' }}</span>
              </button>
              <button v-if="!requirements.length && !failed" class="flex w-full items-center justify-center gap-2 rounded-lg border border-dashed border-line-strong py-4 text-[13px] text-muted hover:text-accent"
                @click="router.push('/requirements?new=1')"><Plus :size="15"/>记录第一条需求</button>
            </section>
          </div>
          <aside class="grid min-w-0 gap-5">
            <section class="panel">
              <div class="section-title">
                <Inbox :size="18"/><h2>收件箱</h2>
                <button @click="router.push('/inbox')">整理 <ArrowRight :size="14"/></button>
              </div>
              <p v-for="item in inboxStore.items.slice(0, 4)" :key="item.id" class="mb-2 truncate" :title="item.title">{{ item.title }}</p>
              <form class="flex items-center gap-2 rounded-lg border border-line-strong px-3 focus-within:border-accent" @submit.prevent="capture">
                <Plus :size="15" class="text-muted"/>
                <input v-model="draft" class="h-11 min-w-0 flex-1 bg-transparent text-[13px] outline-none focus:shadow-none" placeholder="速记一条，回车保存" />
                <button aria-label="保存速记" :disabled="capturing || !draft.trim()" class="rounded-md bg-accent p-1 text-accent-contrast disabled:bg-subtle disabled:text-muted"><CornerDownLeft :size="14"/></button>
              </form>
            </section>
            <section class="panel">
              <div class="section-title"><Folder :size="18"/><h2>我的项目</h2></div>
              <button v-for="project in projectStore.active" :key="project.id" class="project-link" @click="router.push('/p/' + project.id)">
                <span class="size-2 rounded-full" :style="{ background: planDotColor(project.id) }" />
                <span class="flex-1 truncate text-left">{{ project.name }}</span><ArrowRight :size="14" class="text-faint"/>
              </button>
              <p v-if="!projectStore.active.length" class="text-[13px] text-muted"><span class="hidden md:inline">展开侧栏，点击项目旁的加号。</span><span class="md:hidden">点击底栏「更多」新建项目。</span></p>
            </section>
            <section class="panel">
              <div class="section-title">
                <BookOpen :size="18"/><h2>本地笔记</h2>
                <button @click="router.push('/local-library')">目录管理 <ArrowRight :size="14"/></button>
              </div>
              <button v-for="item in recentNotes" :key="item.id" class="summary-row" @click="openNote(item.id)">{{ item.title }}</button>
              <p v-if="!recentNotes.length" class="text-[13px] text-muted">{{ bridge ? '尚无授权笔记' : '请在桌面端检索已授权的笔记。' }}</p>
            </section>
          </aside>
        </div>
      </template>
    </div>
  </div>
</template>

<style scoped>
.welcome h1 { font-size: clamp(24px, 2.2vw, 32px); }
.welcome b { margin-left: 3px; font-size: 16px; color: var(--text-strong); }
.summary-row, .project-link { width: 100%; display: flex; gap: 12px; align-items: center; padding: 10px 0; }
.summary-row { flex-direction: column; text-align: left; align-items: start; gap: 6px; }
.summary-row span { font-size: 13px; color: var(--text-muted); }
.summary-row + .summary-row, .project-link + .project-link { border-top: 1px solid var(--border); }
.summary-row:hover, .project-link:hover { color: var(--accent); }
</style>
