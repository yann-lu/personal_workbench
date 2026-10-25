<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { format } from 'date-fns'
import { Check, Plus, RotateCcw } from 'lucide-vue-next'
import Button from '@/shared/ui/Button.vue'
import Dialog from '@/shared/ui/Dialog.vue'
import EmptyState from '@/shared/ui/EmptyState.vue'
import Input from '@/shared/ui/Input.vue'
import Spinner from '@/shared/ui/Spinner.vue'
import Tag from '@/shared/ui/Tag.vue'
import { useToastStore } from '@/shared/ui/toast-store'
import type { ID, TagColor } from '@/shared/types'
import { pomodoroApi } from '@/entities/pomodoro/api'
import type {
  PomodoroMode,
  PomodoroSessionPageFilter,
  PomodoroSessionSummary,
  PomodoroStats,
  PomodoroStatsRange,
  PomodoroStatus,
} from '@/entities/pomodoro/types'
import { useProjectStore } from '@/entities/project/store'
import { useTaskStore } from '@/entities/task/store'
import StatCard from './StatCard.vue'
import TrendChart from './TrendChart.vue'
import DistChart from './DistChart.vue'

const PAGE_SIZE = 20

const taskStore = useTaskStore()
const projectStore = useProjectStore()
const toast = useToastStore()

// ── 统计：范围切换（今日/本周/本月/近30天/近90天/全部），明细筛选独立于统计范围 ──
const RANGES: { key: PomodoroStatsRange; label: string }[] = [
  { key: 'today', label: '今日' },
  { key: 'week', label: '本周' },
  { key: 'month', label: '本月' },
  { key: 'last30', label: '近30天' },
  { key: 'last90', label: '近90天' },
  { key: 'all', label: '全部' },
]
const RANGE_LABELS = Object.fromEntries(RANGES.map((r) => [r.key, r.label])) as Record<
  PomodoroStatsRange,
  string
>

const loading = ref(true)
const loadFailed = ref(false)
const range = ref<PomodoroStatsRange>('week')
const stats = ref<PomodoroStats | null>(null)

const rangeLabel = computed(() => RANGE_LABELS[stats.value?.range ?? range.value])

onMounted(() => {
  void initialLoad()
  // 统计/明细的任务名需要任务缓存；进页面就拉一次（与补录选择器共用）
  void ensureTasksLoaded()
})

async function initialLoad(): Promise<void> {
  loading.value = true
  loadFailed.value = false
  try {
    const [statsData, firstPage] = await Promise.all([
      pomodoroApi.stats(range.value),
      pomodoroApi.page(1, PAGE_SIZE, pageFilter()),
    ])
    stats.value = statsData
    records.value = firstPage.records
    total.value = firstPage.total
    pageNumber.value = 1
  } catch {
    loadFailed.value = true
  } finally {
    loading.value = false
  }
}

/** 范围切换只重拉统计，明细保持不动（两者独立） */
async function switchRange(next: PomodoroStatsRange): Promise<void> {
  if (range.value === next) return
  range.value = next
  await loadStats()
}

// ── 明细：筛选（模式/状态/日期区间）+ 真分页 ──
const records = ref<PomodoroSessionSummary[]>([])
const total = ref(0)
const pageNumber = ref(1)
const pageLoading = ref(false)

const filterMode = ref<'' | '1' | '2' | '3'>('')
const filterStatus = ref<'' | '2' | '3'>('')
const filterFrom = ref('')
const filterTo = ref('')

const hasFilters = computed(
  () => !!(filterMode.value || filterStatus.value || filterFrom.value || filterTo.value),
)
const totalPages = computed(() => Math.max(1, Math.ceil(total.value / PAGE_SIZE)))

watch([filterMode, filterStatus, filterFrom, filterTo], () => {
  pageNumber.value = 1
  void loadPage()
})

function pageFilter(): PomodoroSessionPageFilter {
  return {
    mode: filterMode.value ? (Number(filterMode.value) as PomodoroMode) : undefined,
    status: filterStatus.value ? (Number(filterStatus.value) as PomodoroStatus) : undefined,
    from: filterFrom.value || undefined,
    to: filterTo.value || undefined,
  }
}

function resetFilters(): void {
  filterMode.value = ''
  filterStatus.value = ''
  filterFrom.value = ''
  filterTo.value = ''
}

async function loadPage(): Promise<void> {
  pageLoading.value = true
  try {
    const data = await pomodoroApi.page(pageNumber.value, PAGE_SIZE, pageFilter())
    records.value = data.records
    total.value = data.total
    // 筛选条件变化后当前页可能越界（如末页被筛空），回退到最后一页重拉
    const maxPage = Math.max(1, Math.ceil(data.total / PAGE_SIZE))
    if (data.records.length === 0 && data.total > 0 && pageNumber.value > maxPage) {
      pageNumber.value = maxPage
      const retry = await pomodoroApi.page(maxPage, PAGE_SIZE, pageFilter())
      records.value = retry.records
      total.value = retry.total
    }
  } catch {
    toast.error('加载明细失败，请重试')
  } finally {
    pageLoading.value = false
  }
}

async function goPage(target: number): Promise<void> {
  if (pageLoading.value) return
  const clamped = Math.min(Math.max(1, target), totalPages.value)
  if (clamped === pageNumber.value) return
  pageNumber.value = clamped
  await loadPage()
}

// ── 手动补录：不经计时器直接记一条已完成专注（mode=3，明细里显示「补录」）──
const manualOpen = ref(false)
const manualSaving = ref(false)
const manualTaskId = ref<ID | null>(null)
const manualDate = ref('')
const manualTime = ref('')
const manualMinutes = ref('25')

const pickerQuery = ref('')
const pickerLoaded = ref(false)

interface PickableTask {
  id: ID
  title: string
  projectName: string
}

const allTasks = computed<PickableTask[]>(() =>
  projectStore.active.flatMap((p) =>
    taskStore.tasks(p.id).map((t) => ({ id: t.id, title: t.title, projectName: p.name })),
  ),
)

const pickerTasks = computed(() => {
  const q = pickerQuery.value.trim().toLowerCase()
  return allTasks.value
    .filter((t) => !q || t.title.toLowerCase().includes(q))
    .slice(0, 80)
})

/** 开始 = 日期 + 时间；结束 = 开始 + 时长。任一项不完整则不展示 */
const manualPreview = computed(() => {
  const minutes = Math.floor(Number(manualMinutes.value))
  if (!manualDate.value || !manualTime.value || !Number.isFinite(minutes) || minutes < 1) return null
  const start = new Date(`${manualDate.value}T${manualTime.value}`)
  if (Number.isNaN(start.getTime())) return null
  const end = new Date(start.getTime() + minutes * 60000)
  return `${format(start, 'MM-dd HH:mm')} 开始 · ${minutes} 分钟 → ${format(end, 'HH:mm')} 结束`
})

function openManual(): void {
  manualTaskId.value = null
  pickerQuery.value = ''
  manualDate.value = format(new Date(), 'yyyy-MM-dd')
  manualTime.value = format(new Date(), 'HH:mm')
  manualMinutes.value = '25'
  manualOpen.value = true
  void ensureTasksLoaded()
}

/** 补录任务选择器的数据面：所有未归档项目的任务（首次打开时拉一次） */
async function ensureTasksLoaded(): Promise<void> {
  if (pickerLoaded.value) return
  try {
    await projectStore.load()
    await Promise.all(projectStore.active.map((p) => taskStore.loadFor(p.id)))
  } catch {
    // 选择器置空兜底，不阻塞补录
  } finally {
    pickerLoaded.value = true
  }
}

function togglePickerTask(task: PickableTask): void {
  manualTaskId.value = manualTaskId.value === task.id ? null : task.id
}

async function confirmManual(): Promise<void> {
  if (manualSaving.value) return
  const minutes = Math.floor(Number(manualMinutes.value))
  if (!manualDate.value || !manualTime.value) {
    toast.error('请选择开始日期与时间')
    return
  }
  if (!Number.isFinite(minutes) || minutes < 1 || minutes > 1440) {
    toast.error('时长仅支持 1-1440 分钟')
    return
  }
  manualSaving.value = true
  try {
    await pomodoroApi.createManual({
      taskId: manualTaskId.value,
      startedAt: `${manualDate.value}T${manualTime.value}`,
      durationMinutes: minutes,
    })
    manualOpen.value = false
    toast.success('已添加专注记录')
    // 统计与明细都受新记录影响，各自按当前范围/筛选刷新
    pageNumber.value = 1
    await Promise.all([loadStats(), loadPage()])
  } catch {
    toast.error('添加失败，请稍后重试')
  } finally {
    manualSaving.value = false
  }
}

/** 按当前范围重拉统计；失败只提示不抛出（补录后刷新等调用方无需各自兜底） */
async function loadStats(): Promise<void> {
  try {
    stats.value = await pomodoroApi.stats(range.value)
  } catch {
    toast.error('加载统计失败，请重试')
  }
}

// ── 展示工具 ──────────────────────────────────────────────
/** 时长人性化：< 1min → "N 秒"；< 1h → "N 分钟"；否则 "H 小时 M 分钟" */
function humanizeDuration(totalSeconds: number): string {
  const safe = Math.max(0, Math.floor(totalSeconds))
  if (safe < 60) return `${safe} 秒`
  const hours = Math.floor(safe / 3600)
  const minutes = Math.floor((safe % 3600) / 60)
  if (hours === 0) return `${minutes} 分钟`
  return `${hours} 小时 ${minutes} 分钟`
}

/** 后端可能是 "yyyy-MM-dd HH:mm:ss"（Safari 的 Date.parse 不认），统一转 T 分隔 */
function toMillis(value: string): number {
  const normalized = /^\d{4}-\d{2}-\d{2} /.test(value) ? value.replace(' ', 'T') : value
  return Date.parse(normalized)
}

function pad2(n: number): string {
  return String(n).padStart(2, '0')
}

function formatStartedAt(value: string): string {
  const ms = toMillis(value)
  if (Number.isNaN(ms)) return value
  const d = new Date(ms)
  const time = `${pad2(d.getHours())}:${pad2(d.getMinutes())}`
  const now = new Date()
  const sameDay =
    d.getFullYear() === now.getFullYear() &&
    d.getMonth() === now.getMonth() &&
    d.getDate() === now.getDate()
  if (sameDay) return `今天 ${time}`
  const monthDay = `${d.getMonth() + 1}/${d.getDate()}`
  return d.getFullYear() === now.getFullYear()
    ? `${monthDay} ${time}`
    : `${d.getFullYear()}/${monthDay} ${time}`
}

/** 任务名补齐：只查已加载的任务缓存，取不到视为已删除（不主动拉全量任务） */
function taskTitle(taskId: string | null): string {
  if (taskId == null) return '未关联任务'
  return taskStore.getTask(taskId)?.title ?? '已删除任务'
}

function modeLabel(mode: PomodoroMode): string {
  if (mode === 1) return '正计时'
  if (mode === 3) return '补录'
  return '倒计时'
}

function statusMeta(status: PomodoroStatus): { label: string; color: TagColor } {
  if (status === 2) return { label: '完成', color: 'green' }
  if (status === 3) return { label: '中断', color: 'gray' }
  return { label: '进行中', color: 'blue' }
}

// ── 概览卡：8 张，全部跟随统计范围 ──
interface OverviewCard {
  label: string
  value: string
  hint?: string
}

const overviewCards = computed<OverviewCard[]>(() => {
  const s = stats.value
  if (!s) return []
  // daily 由后端按 rangeStart..today 逐日补零生成，长度即范围覆盖的自然日数
  const calendarDays = s.daily.length
  const finishRate =
    s.totalCount + s.interruptedCount > 0
      ? Math.round((s.totalCount / (s.totalCount + s.interruptedCount)) * 100)
      : null
  const label = rangeLabel.value
  return [
    {
      label: `${label}专注`,
      value: humanizeDuration(s.totalSeconds),
      hint: calendarDays > 1 ? `日均 ${humanizeDuration(s.totalSeconds / calendarDays)}` : undefined,
    },
    { label: `${label}完成`, value: `${s.totalCount} 次` },
    { label: '专注天数', value: `${s.focusDays} 天` },
    {
      label: '中断次数',
      value: `${s.interruptedCount} 次`,
      hint: finishRate == null ? undefined : `完成率 ${finishRate}%`,
    },
    { label: '单次平均', value: humanizeDuration(s.avgSessionSeconds) },
    { label: '最长单次', value: humanizeDuration(s.maxSessionSeconds) },
    { label: '连续专注', value: `${s.streakCurrent} 天`, hint: `最长 ${s.streakLongest} 天` },
    { label: '累计专注', value: humanizeDuration(s.allTimeSeconds), hint: `共 ${s.allTimeCount} 次专注` },
  ]
})

/** 趋势聚合粒度提示（阈值与 TrendChart 内 DAILY_MAX/WEEKLY_MAX 保持一致） */
const trendGranularity = computed(() => {
  const n = stats.value?.daily.length ?? 0
  if (n <= 31) return '按天'
  if (n <= 120) return '按周聚合'
  return '按月聚合'
})

// ── 分布图数据 ──
const WEEKDAY_LABELS = ['周一', '周二', '周三', '周四', '周五', '周六', '周日']

const hourItems = computed(() =>
  (stats.value?.hourDist ?? []).map((h) => ({
    key: h.hour,
    label: String(h.hour),
    seconds: h.seconds,
    count: h.count,
  })),
)

const weekdayItems = computed(() =>
  (stats.value?.weekdayDist ?? []).map((w) => ({
    key: w.weekday,
    label: WEEKDAY_LABELS[w.weekday - 1] ?? String(w.weekday),
    seconds: w.seconds,
    count: w.count,
  })),
)

// ── 项目分布：横条 Top8 + 其他合并 ──
const MAX_PROJECT_BARS = 8

interface ProjectBar {
  id: string
  name: string
  seconds: number
  count: number
  pct: number
}

const projectBars = computed<ProjectBar[]>(() => {
  const list = stats.value?.projectStats ?? []
  if (list.length === 0) return []
  const max = Math.max(1, ...list.map((p) => p.seconds))
  const named = list.map((p) => ({
    id: p.projectId,
    name: projectStore.getById(p.projectId)?.name ?? '已删除项目',
    seconds: p.seconds,
    count: p.count,
    pct: Math.max(4, Math.round((p.seconds / max) * 100)),
  }))
  if (named.length <= MAX_PROJECT_BARS) return named
  const top = named.slice(0, MAX_PROJECT_BARS)
  const rest = named.slice(MAX_PROJECT_BARS)
  const restSeconds = rest.reduce((sum, p) => sum + p.seconds, 0)
  top.push({
    id: 'other',
    name: `其他 ${rest.length} 个项目`,
    seconds: restSeconds,
    count: rest.reduce((sum, p) => sum + p.count, 0),
    pct: Math.max(4, Math.round((restSeconds / max) * 100)),
  })
  return top
})
</script>

<template>
  <div>
    <!-- 加载中 -->
    <div v-if="loading" class="flex h-[360px] items-center justify-center">
      <Spinner :size="20" />
    </div>

    <!-- 加载失败 -->
    <EmptyState
      v-else-if="loadFailed"
      title="统计加载失败"
      hint="网络似乎不太顺畅，请稍后重试。"
      cta="重试"
      @action="initialLoad"
    />

    <!-- 无任何记录 -->
    <EmptyState
      v-else-if="stats && stats.allTimeCount === 0"
      title="还没有专注记录"
      hint="完成一次专注，或手动补录一条，这里会展示时长趋势、分布、排行与明细。"
      cta="手动添加记录"
      @action="openManual"
    />

    <!-- 仪表盘布局：范围行 / 概览卡 / 趋势 / 分布 / 排行 / 明细，宽屏分区铺开 -->
    <div v-else-if="stats" class="flex flex-col gap-4">
      <!-- 范围切换 + 今日常驻 -->
      <div class="flex flex-wrap items-center justify-between gap-3">
        <div class="inline-flex rounded-[8px] bg-[var(--bg-subtle)] p-1">
          <button
            v-for="r in RANGES"
            :key="r.key"
            type="button"
            class="h-7 rounded-[8px] px-3 text-[12px] transition-colors duration-[var(--dur-micro)] ease-[var(--ease-micro)]"
            :class="
              range === r.key
                ? 'bg-[var(--bg-surface)] font-semibold text-[var(--text-strong)]'
                : 'text-[var(--text-muted)] hover:text-[var(--text)]'
            "
            @click="switchRange(r.key)"
          >
            {{ r.label }}
          </button>
        </div>
        <span class="tnum text-[12px] text-[var(--text-faint)]">
          今日 {{ humanizeDuration(stats.todaySeconds) }} · {{ stats.todayCount }} 次
        </span>
      </div>

      <!-- 汇总卡片 ×8：宽屏两行铺开 -->
      <section>
        <div class="mb-3 flex items-baseline justify-between">
          <h3 class="text-[13px] font-semibold text-[var(--text-strong)]">概览</h3>
          <span class="text-[12px] text-[var(--text-faint)]">统计仅计入已完成的专注</span>
        </div>
        <div class="grid grid-cols-2 gap-3 lg:grid-cols-4">
          <StatCard v-for="card in overviewCards" :key="card.label" v-bind="card" />
        </div>
      </section>

      <!-- 趋势（今日档单日无趋势，隐藏） -->
      <section
        v-if="stats.range !== 'today'"
        class="rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)] p-4"
      >
        <div class="mb-3 flex items-baseline justify-between">
          <h3 class="text-[13px] font-semibold text-[var(--text-strong)]">专注趋势 · {{ rangeLabel }}</h3>
          <span class="text-[12px] text-[var(--text-faint)]">{{ trendGranularity }}</span>
        </div>
        <TrendChart :daily="stats.daily" :format-duration="humanizeDuration" />
      </section>

      <!-- 分布：时段 + 星期（按开始时间归属） -->
      <div class="grid gap-4 lg:grid-cols-2">
        <section class="rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)] p-4">
          <div class="mb-3 flex items-baseline justify-between">
            <h3 class="text-[13px] font-semibold text-[var(--text-strong)]">时段分布</h3>
            <span class="text-[12px] text-[var(--text-faint)]">{{ rangeLabel }} · 按开始时间</span>
          </div>
          <DistChart :items="hourItems" :format-duration="humanizeDuration" :label-every="3" />
        </section>
        <section class="rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)] p-4">
          <div class="mb-3 flex items-baseline justify-between">
            <h3 class="text-[13px] font-semibold text-[var(--text-strong)]">星期分布</h3>
            <span class="text-[12px] text-[var(--text-faint)]">{{ rangeLabel }}</span>
          </div>
          <DistChart :items="weekdayItems" :format-duration="humanizeDuration" />
        </section>
      </div>

      <!-- 排行：任务 Top + 项目分布 -->
      <div class="grid gap-4 lg:grid-cols-2">
        <section class="rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)] p-4">
          <h3 class="mb-1 text-[13px] font-semibold text-[var(--text-strong)]">任务 Top · {{ rangeLabel }}</h3>
          <ol v-if="stats.taskTop.length > 0">
            <li
              v-for="(item, index) in stats.taskTop"
              :key="item.taskId"
              class="flex items-center gap-3 border-b border-[var(--border)] py-2.5 last:border-b-0"
            >
              <span class="tnum w-5 shrink-0 text-center text-[12px] text-[var(--text-faint)]">{{ index + 1 }}</span>
              <span
                class="min-w-0 flex-1 truncate text-[13px] text-[var(--text)]"
                :title="taskTitle(item.taskId)"
              >
                {{ taskTitle(item.taskId) }}
              </span>
              <span class="tnum shrink-0 text-[12px] text-[var(--text-muted)]">{{ humanizeDuration(item.seconds) }}</span>
              <span class="tnum w-[48px] shrink-0 text-right text-[12px] text-[var(--text-faint)]">{{ item.count }} 次</span>
            </li>
          </ol>
          <p v-else class="py-3 text-[13px] text-[var(--text-muted)]">{{ rangeLabel }}暂无关联任务的专注记录。</p>
        </section>

        <section class="rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)] p-4">
          <h3 class="mb-1 text-[13px] font-semibold text-[var(--text-strong)]">项目分布 · {{ rangeLabel }}</h3>
          <ul v-if="projectBars.length > 0">
            <li
              v-for="bar in projectBars"
              :key="bar.id"
              class="flex items-center gap-3 border-b border-[var(--border)] py-2.5 last:border-b-0"
            >
              <span class="w-[104px] shrink-0 truncate text-[13px] text-[var(--text)]" :title="bar.name">
                {{ bar.name }}
              </span>
              <div class="h-[8px] min-w-0 flex-1 overflow-hidden rounded-full bg-[var(--bg-subtle)]">
                <div class="h-full rounded-full bg-[var(--accent)]" :style="{ width: `${bar.pct}%` }" />
              </div>
              <span class="tnum w-[84px] shrink-0 text-right text-[12px] text-[var(--text-muted)]">
                {{ humanizeDuration(bar.seconds) }}
              </span>
              <span class="tnum w-[44px] shrink-0 text-right text-[12px] text-[var(--text-faint)]">{{ bar.count }} 次</span>
            </li>
          </ul>
          <p v-else class="py-3 text-[13px] text-[var(--text-muted)]">{{ rangeLabel }}暂无关联项目的专注记录。</p>
        </section>
      </div>

      <!-- 明细记录（筛选 + 真分页；右上角手动补录入口） -->
      <section class="rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)] p-4">
        <div class="mb-2 flex items-center justify-between">
          <div class="flex items-baseline gap-2">
            <h3 class="text-[13px] font-semibold text-[var(--text-strong)]">专注明细</h3>
            <span class="tnum text-[12px] text-[var(--text-faint)]">共 {{ total }} 条</span>
          </div>
          <Button variant="secondary" size="sm" @click="openManual">
            <template #icon><Plus :size="13" /></template>
            手动添加
          </Button>
        </div>

        <!-- 筛选行 -->
        <div class="flex flex-wrap items-center gap-2 border-b border-[var(--border)] pb-2.5">
          <select
            v-model="filterMode"
            class="h-7 rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)] px-1.5 text-[12px]"
            aria-label="按模式筛选"
          >
            <option value="">全部模式</option>
            <option value="1">正计时</option>
            <option value="2">倒计时</option>
            <option value="3">补录</option>
          </select>
          <select
            v-model="filterStatus"
            class="h-7 rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)] px-1.5 text-[12px]"
            aria-label="按状态筛选"
          >
            <option value="">全部状态</option>
            <option value="2">完成</option>
            <option value="3">中断</option>
          </select>
          <div class="w-[140px]">
            <Input v-model="filterFrom" type="date" aria-label="开始日期" />
          </div>
          <span class="text-[12px] text-[var(--text-faint)]">~</span>
          <div class="w-[140px]">
            <Input v-model="filterTo" type="date" aria-label="结束日期" />
          </div>
          <Button v-if="hasFilters" variant="ghost" size="sm" @click="resetFilters">
            <template #icon><RotateCcw :size="12" /></template>
            重置
          </Button>
        </div>

        <div class="flex items-center gap-3 border-b border-[var(--border)] py-2 text-[11px] text-[var(--text-faint)]">
          <span class="w-[52px] shrink-0">模式</span>
          <span class="min-w-0 flex-1">任务</span>
          <span class="w-[96px] shrink-0">开始时间</span>
          <span class="w-[72px] shrink-0 text-right">时长</span>
          <span class="w-[56px] shrink-0 text-right">状态</span>
        </div>

        <ul :class="pageLoading ? 'pointer-events-none opacity-50' : ''">
          <li
            v-for="session in records"
            :key="session.id"
            class="flex items-center gap-3 border-b border-[var(--border)] py-2.5 last:border-b-0"
            :class="session.status === 3 ? 'opacity-50' : ''"
          >
            <span class="w-[52px] shrink-0 text-[12px] text-[var(--text-muted)]">{{ modeLabel(session.mode) }}</span>
            <span
              class="min-w-0 flex-1 truncate text-[13px]"
              :class="session.taskId == null ? 'text-[var(--text-faint)]' : 'text-[var(--text)]'"
              :title="taskTitle(session.taskId)"
            >
              {{ taskTitle(session.taskId) }}
            </span>
            <span class="tnum w-[96px] shrink-0 text-[12px] text-[var(--text-muted)]">{{ formatStartedAt(session.startedAt) }}</span>
            <span class="tnum w-[72px] shrink-0 text-right text-[12px] text-[var(--text)]">{{ humanizeDuration(session.elapsedSeconds) }}</span>
            <span class="w-[56px] shrink-0 text-right">
              <Tag :color="statusMeta(session.status).color" :label="statusMeta(session.status).label" />
            </span>
          </li>
          <li v-if="records.length === 0" class="py-6 text-center text-[13px] text-[var(--text-muted)]">
            {{ hasFilters ? '没有符合条件的专注记录' : '暂无专注明细' }}
          </li>
        </ul>

        <!-- 分页 -->
        <div v-if="total > 0" class="mt-3 flex items-center justify-between">
          <span class="tnum text-[12px] text-[var(--text-faint)]">
            共 {{ total }} 条 · 第 {{ pageNumber }} / {{ totalPages }} 页
          </span>
          <div class="flex gap-2">
            <Button variant="secondary" size="sm" :disabled="pageNumber <= 1 || pageLoading" @click="goPage(pageNumber - 1)">
              上一页
            </Button>
            <Button variant="secondary" size="sm" :disabled="pageNumber >= totalPages || pageLoading" @click="goPage(pageNumber + 1)">
              下一页
            </Button>
          </div>
        </div>
      </section>
    </div>

    <!-- 手动补录弹窗：任务选择用内联搜索列表（FloatLayer z-90 会被 Dialog z-150 压住，不能用 Popover） -->
    <Dialog :open="manualOpen" title="手动添加专注" @close="manualOpen = false">
      <div class="flex flex-col gap-3">
        <div>
          <p class="mb-1 text-[12px] text-[var(--text-muted)]">关联任务（可选）</p>
          <Input v-model="pickerQuery" placeholder="搜索任务名，点击下方结果选择或取消" />
          <div class="mt-1.5 max-h-[180px] overflow-y-auto rounded-[8px] border border-[var(--border)]">
            <button
              v-for="task in pickerTasks"
              :key="task.id"
              class="flex w-full items-center gap-2 border-b border-[var(--border)] px-2.5 py-2 text-left text-[13px] text-[var(--text)] transition-colors duration-[var(--dur-micro)] last:border-b-0 hover:bg-[var(--bg-hover)]"
              :class="manualTaskId === task.id ? 'bg-[var(--bg-selected)] font-semibold text-[var(--accent)]' : ''"
              @click="togglePickerTask(task)"
            >
              <span class="min-w-0 flex-1 truncate">{{ task.title }}</span>
              <span class="shrink-0 text-[11px] text-[var(--text-faint)]">{{ task.projectName }}</span>
              <Check v-if="manualTaskId === task.id" :size="14" class="shrink-0 text-[var(--accent)]" />
            </button>
            <p
              v-if="!pickerTasks.length"
              class="px-2.5 py-4 text-center text-[12px] text-[var(--text-faint)]"
            >
              {{ allTasks.length ? '没有匹配的任务' : '暂无任务，可不关联直接记录' }}
            </p>
          </div>
        </div>
        <div class="grid grid-cols-2 gap-3">
          <div>
            <p class="mb-1 text-[12px] text-[var(--text-muted)]">开始日期</p>
            <Input v-model="manualDate" type="date" />
          </div>
          <div>
            <p class="mb-1 text-[12px] text-[var(--text-muted)]">开始时间</p>
            <Input v-model="manualTime" type="time" />
          </div>
        </div>
        <div>
          <p class="mb-1 text-[12px] text-[var(--text-muted)]">专注时长（分钟）</p>
          <Input v-model="manualMinutes" type="number" placeholder="25" />
        </div>
        <p v-if="manualPreview" class="text-[12px] text-[var(--text-faint)]">{{ manualPreview }}</p>
      </div>
      <template #footer>
        <Button @click="manualOpen = false">取消</Button>
        <Button variant="primary" :loading="manualSaving" @click="confirmManual">添加</Button>
      </template>
    </Dialog>
  </div>
</template>
