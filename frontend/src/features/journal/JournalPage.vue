<script setup lang="ts">
import { computed, defineComponent, h, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import {
  addDays,
  addMonths,
  format,
  parseISO,
  startOfWeek,
} from 'date-fns'
import {
  ArrowDownRight,
  ArrowUpRight,
  BookOpenCheck,
  Briefcase,
  ChevronLeft,
  ChevronRight,
  Minus,
  Repeat,
  Target,
} from 'lucide-vue-next'
import type { EChartsCoreOption } from 'echarts/core'
import MarkdownEditor from '@/features/task-editor/MarkdownEditor.vue'
import EChart from '@/shared/ui/EChart.vue'
import { fetchAnalytics } from '@/entities/analytics/api'
import type { Analytics, AnalyticsRange } from '@/entities/analytics/types'
import {
  fetchJournalWeekDraft,
  getJournalEntry,
  listJournal,
  saveJournal,
} from '@/entities/journal/api'
import type { JournalWeekDraft } from '@/entities/journal/types'
import { useToastStore } from '@/shared/ui/toast-store'

type Tab = 'analysis' | 'weekly'

const tabs: { key: Tab; label: string }[] = [
  { key: 'analysis', label: '数据分析' },
  { key: 'weekly', label: '周报' },
]

const activeTab = ref<Tab>('analysis')
const toastStore = useToastStore()

/* ---------- 主题色读取（监听 html 属性变化，切主题后重绘） ---------- */

const themeTick = ref(0)
let themeObserver: MutationObserver | null = null

function cssVar(name: string): string {
  return getComputedStyle(document.documentElement)
    .getPropertyValue(name)
    .trim()
}

function tagColor(color: string | null): string {
  if (!color) return cssVar('--text-faint')
  const value = cssVar(`--tag-${color}-dot`)
  return value || cssVar('--text-faint')
}

onMounted(() => {
  themeObserver = new MutationObserver(() => {
    themeTick.value++
  })
  themeObserver.observe(document.documentElement, {
    attributes: true,
    attributeFilter: ['class', 'style', 'data-theme'],
  })
})

onBeforeUnmount(() => themeObserver?.disconnect())

/* ---------- 区间导航 ---------- */

const RANGES: { key: AnalyticsRange; label: string }[] = [
  { key: 'week', label: '周' },
  { key: 'month', label: '月' },
  { key: 'quarter', label: '季' },
  { key: 'year', label: '年' },
]

const range = ref<AnalyticsRange>('week')
const anchorDate = ref<Date>(new Date())

function currentRangeStart(d: Date, r: AnalyticsRange): Date {
  if (r === 'week') return startOfWeek(d, { weekStartsOn: 1 })
  if (r === 'month') return new Date(d.getFullYear(), d.getMonth(), 1)
  if (r === 'quarter') {
    const firstMonth = Math.floor(d.getMonth() / 3) * 3
    return new Date(d.getFullYear(), firstMonth, 1)
  }
  return new Date(d.getFullYear(), 0, 1)
}

function shiftRange(delta: number): void {
  if (range.value === 'week') {
    anchorDate.value = addDays(anchorDate.value, delta * 7)
  } else if (range.value === 'month') {
    anchorDate.value = addMonths(anchorDate.value, delta)
  } else if (range.value === 'quarter') {
    anchorDate.value = addMonths(anchorDate.value, delta * 3)
  } else {
    anchorDate.value = addMonths(anchorDate.value, delta * 12)
  }
}

function goCurrent(): void {
  anchorDate.value = new Date()
}

function changeRange(r: AnalyticsRange): void {
  range.value = r
}

/* ---------- 数据加载 ---------- */

const analytics = ref<Analytics | null>(null)
const loading = ref(false)

const anchorStr = computed(() => format(anchorDate.value, 'yyyy-MM-dd'))
const isCurrentRange = computed(() => {
  if (!analytics.value) return false
  const start = currentRangeStart(new Date(), range.value)
  return format(start, 'yyyy-MM-dd') === analytics.value.start
})

async function loadAnalytics(): Promise<void> {
  loading.value = true
  try {
    analytics.value = await fetchAnalytics(range.value, anchorStr.value)
  } catch {
    toastStore.error('复盘数据加载失败')
    analytics.value = null
  } finally {
    loading.value = false
  }
}

watch([range, anchorStr, activeTab], () => {
  if (activeTab.value === 'analysis') void loadAnalytics()
}, { immediate: true })

/* ---------- 格式化 ---------- */

const WEEKDAY_LABELS = ['周一', '周二', '周三', '周四', '周五', '周六', '周日']

const JOB_STAGE_LABELS: Record<string, string> = {
  applied: '投递中',
  written: '笔试',
  first: '一面',
  second: '二面',
  third: '三面',
  hr: 'HR 面',
  offer: 'Offer',
  closed: '已结束',
}

function formatDuration(totalSeconds: number): string {
  const s = Math.max(0, Math.floor(totalSeconds))
  if (s <= 0) return '0 分钟'
  const minutes = Math.floor(s / 60)
  if (minutes < 60) return `${minutes} 分钟`
  const hours = Math.floor(minutes / 60)
  const rest = minutes % 60
  return rest === 0 ? `${hours} 小时` : `${hours} 小时 ${rest} 分钟`
}

function formatHours(seconds: number): string {
  return (seconds / 3600).toFixed(1)
}

const rangeTitle = computed(() => {
  if (!analytics.value) return ''
  const start = parseISO(analytics.value.start)
  const end = parseISO(analytics.value.end)
  const endDay = addDays(end, -1)
  if (range.value === 'year') return `${start.getFullYear()} 年度`
  if (range.value === 'quarter') {
    const q = Math.floor(start.getMonth() / 3) + 1
    return `${start.getFullYear()} 年第 ${q} 季度`
  }
  if (range.value === 'month') return format(start, 'yyyy 年 M 月')
  return `${format(start, 'M月d日')} – ${format(endDay, 'M月d日')}`
})

type Trend = 'up' | 'down' | 'flat'

function delta(current: number, prev: number): { trend: Trend; text: string } {
  if (prev === 0) {
    if (current === 0) return { trend: 'flat', text: '—' }
    return { trend: 'up', text: '新增' }
  }
  const ratio = ((current - prev) / prev) * 100
  if (Math.abs(ratio) < 1) return { trend: 'flat', text: '0%' }
  return {
    trend: ratio > 0 ? 'up' : 'down',
    text: `${Math.abs(ratio).toFixed(0)}%`,
  }
}

/* ---------- 每日评估（轻量替代日记，仅当前区间含今天时展示） ---------- */

const IMPACT_OPTIONS = [
  { value: 1, label: '低效' },
  { value: 2, label: '一般' },
  { value: 3, label: '不错' },
  { value: 4, label: '很棒' },
]
const ENERGY_OPTIONS = [
  { value: 1, label: '疲惫' },
  { value: 2, label: '正常' },
  { value: 3, label: '充沛' },
]

const evalImpact = ref<number | null>(null)
const evalEnergy = ref<number | null>(null)
const evalNote = ref('')
const evalSaving = ref(false)
const evalLoaded = ref(false)

const showEval = computed(() => {
  if (!analytics.value) return false
  const today = format(new Date(), 'yyyy-MM-dd')
  return today >= analytics.value.start && today < analytics.value.end
})

async function loadEval(): Promise<void> {
  evalLoaded.value = false
  try {
    const todayStr = format(new Date(), 'yyyy-MM-dd')
    const monthItems = await listJournal('daily', todayStr.slice(0, 7))
    const existed = monthItems.find((item) => item.entryDate === todayStr)
    if (existed) {
      const detail = await getJournalEntry(existed.id)
      evalImpact.value = detail.impact ?? null
      evalEnergy.value = detail.energy ?? null
      evalNote.value = detail.content ?? ''
    } else {
      evalImpact.value = null
      evalEnergy.value = null
      evalNote.value = ''
    }
  } catch {
    // 评估加载失败不阻塞页面
  } finally {
    evalLoaded.value = true
  }
}

watch(showEval, (show) => {
  if (show && !evalLoaded.value) void loadEval()
}, { immediate: true })

async function saveEval(): Promise<void> {
  if (evalSaving.value) return
  evalSaving.value = true
  try {
    await saveJournal({
      kind: 'daily',
      entryDate: format(new Date(), 'yyyy-MM-dd'),
      content: evalNote.value.trim() || '（今日未写备注）',
      impact: evalImpact.value ?? undefined,
      energy: evalEnergy.value ?? undefined,
    })
    toastStore.success('今日评估已保存')
  } catch {
    toastStore.error('保存失败，请稍后重试')
  } finally {
    evalSaving.value = false
  }
}

/* ---------- 图表 option ---------- */

// 年热力图 metric：completed=完成任务 focus=专注时长
const yearMetric = ref<'completed' | 'focus'>('completed')

const baseTooltip = computed(() => ({
  backgroundColor: cssVar('--bg-surface'),
  borderColor: cssVar('--border'),
  borderWidth: 1,
  textStyle: { color: cssVar('--text'), fontSize: 12 },
}))

const yearHeatmapOption = computed<EChartsCoreOption>(() => {
  // 依赖 themeTick，切主题后重新读取颜色
  void themeTick.value
  const data = analytics.value?.yearDays ?? []
  const series = data.map((d) => [
    d.date,
    yearMetric.value === 'completed' ? d.completedTasks : Math.round(d.focusSeconds / 60),
  ])
  const max = series.reduce((m, item) => Math.max(m, item[1] as number), 0)
  const label = yearMetric.value === 'completed' ? '完成任务' : '专注分钟'
  return {
    tooltip: {
      ...baseTooltip.value,
      formatter: (p: { value: [string, number] }) =>
        `${p.value[0]}：${p.value[1]} ${label}`,
    },
    visualMap: {
      min: 0,
      max: Math.max(1, max),
      orient: 'horizontal',
      right: 0,
      top: 0,
      itemWidth: 10,
      itemHeight: 80,
      text: ['多', '少'],
      textStyle: { color: cssVar('--text-muted'), fontSize: 11 },
      inRange: { color: ['rgba(94,106,210,0.08)', cssVar('--accent')] },
    },
    calendar: {
      top: 40,
      left: 40,
      right: 20,
      cellSize: ['auto', 14],
      range: analytics.value
        ? [
            format(addDays(parseISO(analytics.value.end), -365), 'yyyy-MM-dd'),
            format(addDays(parseISO(analytics.value.end), -1), 'yyyy-MM-dd'),
          ]
        : format(new Date(), 'yyyy'),
      itemStyle: {
        color: cssVar('--bg-subtle'),
        borderWidth: 3,
        borderColor: cssVar('--bg-surface'),
      },
      splitLine: { show: false },
      yearLabel: { show: false },
      monthLabel: {
        color: cssVar('--text-muted'),
        fontSize: 11,
        nameMap: 'cn',
      },
      dayLabel: {
        color: cssVar('--text-faint'),
        fontSize: 10,
        firstDay: 1,
        nameMap: ['日', '一', '二', '三', '四', '五', '六'],
      },
    },
    series: [
      {
        type: 'heatmap',
        coordinateSystem: 'calendar',
        data: series,
      },
    ],
  }
})

// 区间每日趋势：专注时长柱 + 完成任务折线
const trendOption = computed<EChartsCoreOption>(() => {
  void themeTick.value
  const days = analytics.value?.days ?? []
  const dense = days.length > 60
  return {
    tooltip: {
      ...baseTooltip.value,
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      formatter: (params: { seriesName: string; value: number; name: string }[]) => {
        const lines = [`${params[0]?.name ?? ''}`]
        for (const p of params) {
          if (p.seriesName === '专注时长') {
            lines.push(`专注：${formatDuration(p.value)}`)
          } else {
            lines.push(`完成任务：${p.value} 项`)
          }
        }
        return lines.join('<br/>')
      },
    },
    legend: {
      top: 0,
      right: 0,
      itemWidth: 12,
      itemHeight: 8,
      textStyle: { color: cssVar('--text-muted'), fontSize: 11 },
    },
    grid: { top: 32, left: 48, right: 24, bottom: dense ? 24 : 40 },
    xAxis: {
      type: 'category',
      data: days.map((d) => d.date),
      axisLine: { lineStyle: { color: cssVar('--border') } },
      axisTick: { show: false },
      axisLabel: {
        color: cssVar('--text-muted'),
        fontSize: 10,
        interval: dense ? 29 : 6,
        formatter: (value: string) =>
          dense ? value.slice(0, 7) : value.slice(5),
      },
    },
    yAxis: [
      {
        type: 'value',
        name: '小时',
        nameTextStyle: { color: cssVar('--text-faint'), fontSize: 10 },
        axisLabel: {
          color: cssVar('--text-muted'),
          fontSize: 10,
          formatter: (value: number) => (value / 3600).toFixed(0),
        },
        splitLine: { lineStyle: { color: cssVar('--border') } },
      },
      {
        type: 'value',
        name: '任务',
        nameTextStyle: { color: cssVar('--text-faint'), fontSize: 10 },
        axisLabel: { color: cssVar('--text-muted'), fontSize: 10 },
        splitLine: { show: false },
      },
    ],
    dataZoom: dense ? [{ type: 'inside' }] : undefined,
    series: [
      {
        name: '专注时长',
        type: 'bar',
        data: days.map((d) => d.focusSeconds),
        itemStyle: { color: cssVar('--accent'), borderRadius: [2, 2, 0, 0] },
        barMaxWidth: 16,
      },
      {
        name: '完成任务',
        type: 'line',
        yAxisIndex: 1,
        smooth: true,
        symbol: 'none',
        data: days.map((d) => d.completedCount),
        lineStyle: { color: tagColor('green'), width: 2 },
      },
    ],
  }
})

// 星期×小时热力图
const weekdayHourOption = computed<EChartsCoreOption>(() => {
  void themeTick.value
  const cells = analytics.value?.weekdayHour ?? []
  const data = cells.map((c) => [c.hour, c.weekday - 1, c.value])
  const max = cells.reduce((m, c) => Math.max(m, c.value), 0)
  return {
    tooltip: {
      ...baseTooltip.value,
      formatter: (p: { value: [number, number, number] }) =>
        `${WEEKDAY_LABELS[p.value[1]]} ${p.value[0]}:00：${p.value[2]} 个番茄`,
    },
    grid: { top: 8, left: 48, right: 16, bottom: 28 },
    xAxis: {
      type: 'category',
      data: Array.from({ length: 24 }, (_, i) => i),
      splitArea: { show: false },
      axisLine: { show: false },
      axisTick: { show: false },
      axisLabel: {
        color: cssVar('--text-muted'),
        fontSize: 10,
        interval: 2,
        formatter: (value: number) => `${value}`,
      },
    },
    yAxis: {
      type: 'category',
      data: WEEKDAY_LABELS,
      axisLine: { show: false },
      axisTick: { show: false },
      axisLabel: { color: cssVar('--text-muted'), fontSize: 11 },
    },
    visualMap: {
      show: false,
      min: 0,
      max: Math.max(1, max),
      inRange: { color: ['rgba(94,106,210,0.08)', cssVar('--accent')] },
    },
    series: [
      {
        type: 'heatmap',
        data,
        itemStyle: { borderRadius: 2 },
        label: { show: false },
      },
    ],
  }
})

// 高效时段文字
const bestSlot = computed(() => {
  const cells = analytics.value?.weekdayHour ?? []
  if (cells.length === 0) return null
  const best = cells.reduce((a, b) => (b.value > a.value ? b : a))
  if (best.value < 2) return null
  return `${WEEKDAY_LABELS[best.weekday - 1]} ${best.hour}:00 前后`
})

// 项目榜横向条形
const projectRankOption = computed<EChartsCoreOption>(() => {
  void themeTick.value
  const projects = analytics.value?.projects ?? []
  const top = projects.slice(0, 8)
  return {
    tooltip: {
      ...baseTooltip.value,
      formatter: (p: { name: string; value: number }) =>
        `${p.name}：${formatDuration(p.value)}`,
    },
    grid: { top: 8, left: 8, right: 40, bottom: 8, containLabel: true },
    xAxis: {
      type: 'value',
      axisLabel: {
        color: cssVar('--text-muted'),
        fontSize: 10,
        formatter: (value: number) => formatHours(value),
      },
      splitLine: { lineStyle: { color: cssVar('--border') } },
    },
    yAxis: {
      type: 'category',
      inverse: true,
      data: top.map((p) => p.name),
      axisLine: { show: false },
      axisTick: { show: false },
      axisLabel: { color: cssVar('--text-muted'), fontSize: 11 },
    },
    series: [
      {
        type: 'bar',
        data: top.map((p) => ({
          value: p.focusSeconds,
          itemStyle: { color: tagColor(p.color), borderRadius: [0, 3, 3, 0] },
        })),
        barMaxWidth: 14,
        label: {
          show: true,
          position: 'right',
          color: cssVar('--text-muted'),
          fontSize: 10,
          formatter: (p: { value: number }) => formatHours(p.value as number),
        },
      },
    ],
  }
})

/* ---------- 周报 tab（沿用原逻辑） ---------- */

const weekStart = ref<Date>(startOfWeek(new Date(), { weekStartsOn: 1 }))
const weekStartStr = computed(() => format(weekStart.value, 'yyyy-MM-dd'))
const isThisWeek = computed(
  () =>
    weekStartStr.value ===
    format(startOfWeek(new Date(), { weekStartsOn: 1 }), 'yyyy-MM-dd'),
)
const weekTitle = computed(
  () =>
    `${format(weekStart.value, 'M月d日')} – ${format(addDays(weekStart.value, 6), 'M月d日')}`,
)

const weeklyContent = ref('')
const weeklyEntryId = ref<string | null>(null)
const weeklyReady = ref(false)
const weeklyGen = ref(0)
const generating = ref(false)
const savingWeekly = ref(false)

function shiftWeek(delta: number): void {
  weekStart.value = addDays(weekStart.value, delta * 7)
}

function goThisWeek(): void {
  weekStart.value = startOfWeek(new Date(), { weekStartsOn: 1 })
}

async function loadWeekly(): Promise<void> {
  const startStr = weekStartStr.value
  weeklyReady.value = false
  weeklyEntryId.value = null
  weeklyContent.value = ''
  try {
    const items = await listJournal('weekly', startStr.slice(0, 7))
    if (startStr !== weekStartStr.value) return
    const existed = items.find((item) => item.entryDate === startStr)
    if (existed) {
      const detail = await getJournalEntry(existed.id)
      if (startStr !== weekStartStr.value) return
      weeklyContent.value = detail.content
      weeklyEntryId.value = detail.id
    }
  } catch {
    if (startStr === weekStartStr.value) toastStore.error('周报加载失败')
  } finally {
    if (startStr === weekStartStr.value) weeklyReady.value = true
  }
}

watch([activeTab, weekStartStr], ([tab]) => {
  if (tab === 'weekly') void loadWeekly()
})

function buildWeeklyMarkdown(draft: JournalWeekDraft): string {
  const lines: string[] = []

  lines.push(`## 本周完成（${draft.completedTasks.length} 项）`)
  const groupedIds = new Set(draft.projects.map((p) => p.projectId))
  const groups = draft.projects
    .map((p) => ({
      name: p.name,
      titles: draft.completedTasks
        .filter((t) => t.projectId === p.projectId)
        .map((t) => t.title),
    }))
    .filter((g) => g.titles.length > 0)
  const others = draft.completedTasks.filter(
    (t) => !groupedIds.has(t.projectId),
  )
  if (others.length > 0)
    groups.push({ name: '其他', titles: others.map((t) => t.title) })
  if (groups.length === 0) {
    lines.push('（本周还没有完成的任务）')
  } else {
    for (const g of groups)
      lines.push(`- **${g.name}**：${g.titles.join('、')}`)
  }

  lines.push('')
  lines.push('## 专注时长')
  const focusDays = draft.days.filter((d) => d.focusSeconds > 0)
  if (focusDays.length === 0) {
    lines.push('（本周还没有专注记录）')
  } else {
    for (const d of focusDays) {
      const day = parseISO(d.date)
      const weekday = WEEKDAY_LABELS[(day.getDay() + 6) % 7]
      let line = `- ${format(day, 'M月d日')}（${weekday}）：${formatDuration(d.focusSeconds)}`
      if (d.pomodoroCount > 0) line += `（${d.pomodoroCount} 个番茄）`
      lines.push(line)
    }
  }
  const total = draft.days.reduce((sum, d) => sum + d.focusSeconds, 0)
  lines.push('')
  lines.push(`合计 ${formatDuration(total)}`)

  return lines.join('\n')
}

async function generateDraft(): Promise<void> {
  if (generating.value) return
  generating.value = true
  try {
    const draft = await fetchJournalWeekDraft(weekStartStr.value)
    weeklyContent.value = buildWeeklyMarkdown(draft)
    weeklyGen.value += 1
  } catch {
    toastStore.error('周报数据加载失败')
  } finally {
    generating.value = false
  }
}

async function saveWeekly(): Promise<void> {
  if (savingWeekly.value) return
  savingWeekly.value = true
  try {
    const detail = await saveJournal({
      kind: 'weekly',
      entryDate: weekStartStr.value,
      content: weeklyContent.value,
    })
    weeklyEntryId.value = detail.id
    toastStore.success('已保存')
  } catch {
    toastStore.error('保存失败，请稍后重试')
  } finally {
    savingWeekly.value = false
  }
}

/** 环比小徽标（内联组件，避免再拆文件） */
const DeltaBadge = defineComponent({
  name: 'DeltaBadge',
  props: {
    delta: {
      type: Object as () => { trend: Trend; text: string },
      required: true,
    },
  },
  setup(props) {
    return () => {
      const { trend, text } = props.delta
      const color =
        trend === 'up'
          ? 'var(--success, #1f8d52)'
          : trend === 'down'
            ? 'var(--danger, #d24040)'
            : 'var(--text-faint)'
      const icon =
        trend === 'up'
          ? h(ArrowUpRight, { size: 11 })
          : trend === 'down'
            ? h(ArrowDownRight, { size: 11 })
            : h(Minus, { size: 11 })
      return h(
        'div',
        {
          class: 'mt-1 flex items-center gap-0.5 text-[11px] tabular-nums',
          style: { color },
        },
        [icon, h('span', text)],
      )
    }
  },
})
</script>

<template>
  <div class="h-full overflow-y-auto">
    <div class="anim-view w-full max-w-[1080px] px-8 pt-10 pb-16">
      <h2 class="text-[22px] font-bold tracking-tight text-[var(--text-strong)]">复盘</h2>

      <div class="mt-6 inline-flex rounded-[8px] border border-[var(--border)] bg-[var(--bg-subtle)] p-1">
        <button
          v-for="tab in tabs"
          :key="tab.key"
          class="h-8 rounded-[8px] px-6 text-[13px] transition-all duration-[var(--dur-micro)] ease-[var(--ease-micro)]"
          :class="
            activeTab === tab.key
              ? 'bg-[var(--bg-surface)] text-[var(--text-strong)]'
              : 'text-[var(--text-muted)] hover:text-[var(--text)]'
          "
          @click="activeTab = tab.key"
        >
          {{ tab.label }}
        </button>
      </div>

      <!-- ============ 数据分析 tab ============ -->
      <template v-if="activeTab === 'analysis'">
        <!-- 区间切换 + 导航 -->
        <div class="mt-8 flex flex-wrap items-center gap-3">
          <div class="inline-flex rounded-[8px] border border-[var(--border)] bg-[var(--bg-subtle)] p-[3px]">
            <button
              v-for="r in RANGES"
              :key="r.key"
              class="h-7 rounded-[5px] px-3.5 text-[12px] transition-all duration-[var(--dur-micro)]"
              :class="
                range === r.key
                  ? 'bg-[var(--bg-surface)] text-[var(--text-strong)] shadow-[0_1px_2px_rgba(0,0,0,0.06)]'
                  : 'text-[var(--text-muted)] hover:text-[var(--text)]'
              "
              @click="changeRange(r.key)"
            >
              {{ r.label }}
            </button>
          </div>

          <div class="flex items-center gap-1">
            <button class="nav-btn" aria-label="上一区间" @click="shiftRange(-1)">
              <ChevronLeft :size="16" />
            </button>
            <button
              class="h-8 rounded-[8px] border border-[var(--control-border)] px-3 text-[12px] text-[var(--text-muted)] transition-colors duration-[var(--dur-micro)] hover:bg-[var(--bg-hover)] hover:text-[var(--text)]"
              @click="goCurrent"
            >
              本{{ range === 'week' ? '周' : range === 'month' ? '月' : range === 'quarter' ? '季' : '年' }}
            </button>
            <button
              class="nav-btn"
              :class="{ 'opacity-40 pointer-events-none': isCurrentRange }"
              aria-label="下一区间"
              @click="shiftRange(1)"
            >
              <ChevronRight :size="16" />
            </button>
          </div>
          <span class="ml-1 text-[16px] font-semibold text-[var(--text-strong)]">{{ rangeTitle }}</span>
        </div>

        <!-- 每日评估（替代日记） -->
        <section
          v-if="showEval && evalLoaded"
          class="mt-6 rounded-[12px] border border-[var(--border)] bg-[var(--bg-surface)] px-5 py-4"
        >
          <div class="flex items-center justify-between">
            <h3 class="text-[13px] font-semibold text-[var(--text-strong)]">结束今天</h3>
            <span class="text-[11px] text-[var(--text-faint)]">30 秒回顾，不用写日记</span>
          </div>

          <div class="mt-3 flex flex-wrap items-center gap-x-6 gap-y-3">
            <div class="flex items-center gap-2">
              <span class="text-[11px] text-[var(--text-muted)]">产出</span>
              <div class="flex rounded-[8px] border border-[var(--border)] p-[2px]">
                <button
                  v-for="opt in IMPACT_OPTIONS"
                  :key="opt.value"
                  class="h-6 rounded-[5px] px-2 text-[11px] transition-colors"
                  :class="
                    evalImpact === opt.value
                      ? 'bg-[var(--accent)] text-[var(--accent-contrast)]'
                      : 'text-[var(--text-muted)] hover:text-[var(--text)]'
                  "
                  @click="evalImpact = opt.value"
                >
                  {{ opt.label }}
                </button>
              </div>
            </div>

            <div class="flex items-center gap-2">
              <span class="text-[11px] text-[var(--text-muted)]">状态</span>
              <div class="flex rounded-[8px] border border-[var(--border)] p-[2px]">
                <button
                  v-for="opt in ENERGY_OPTIONS"
                  :key="opt.value"
                  class="h-6 rounded-[5px] px-2 text-[11px] transition-colors"
                  :class="
                    evalEnergy === opt.value
                      ? 'bg-[var(--accent)] text-[var(--accent-contrast)]'
                      : 'text-[var(--text-muted)] hover:text-[var(--text)]'
                  "
                  @click="evalEnergy = opt.value"
                >
                  {{ opt.label }}
                </button>
              </div>
            </div>
          </div>

          <input
            v-model="evalNote"
            type="text"
            placeholder="一句话备注（可选）"
            class="mt-3 h-9 w-full rounded-[8px] border border-[var(--control-border)] bg-[var(--bg-subtle)] px-3 text-[12.5px] text-[var(--text)] placeholder:text-[var(--text-faint)] focus:border-[var(--accent)] focus:outline-none"
            @keydown.enter="saveEval"
          />

          <div class="mt-3 flex justify-end">
            <button
              class="h-8 rounded-[8px] bg-[var(--accent)] px-4 text-[12.5px] font-semibold text-[var(--accent-contrast)] transition-all duration-[var(--dur-micro)] hover:bg-[var(--accent-hover)] active:scale-[0.98] disabled:opacity-60"
              :disabled="evalSaving"
              @click="saveEval"
            >
              {{ evalSaving ? '保存中…' : '保存评估' }}
            </button>
          </div>
        </section>

        <!-- KPI 卡 -->
        <div class="mt-6 grid grid-cols-2 gap-3 md:grid-cols-5">
          <div class="kpi-card">
            <div class="flex items-center gap-1 text-[11px] text-[var(--text-muted)]">
              <Target :size="12" /> 完成任务
            </div>
            <div class="mt-1 text-[20px] font-semibold tabular-nums text-[var(--text-strong)]">
              {{ loading ? '—' : analytics?.kpi.completedTasks }}
            </div>
            <DeltaBadge v-if="analytics" :delta="delta(analytics.kpi.completedTasks, analytics.kpi.prev.completedTasks)" />
          </div>

          <div class="kpi-card">
            <p class="text-[11px] text-[var(--text-muted)]">专注总时长</p>
            <div class="mt-1 truncate text-[20px] font-semibold tabular-nums text-[var(--text-strong)]">
              {{ loading ? '—' : formatDuration(analytics?.kpi.focusSeconds ?? 0) }}
            </div>
            <DeltaBadge v-if="analytics" :delta="delta(analytics.kpi.focusSeconds, analytics.kpi.prev.focusSeconds)" />
          </div>

          <div class="kpi-card">
            <p class="text-[11px] text-[var(--text-muted)]">番茄钟</p>
            <div class="mt-1 text-[20px] font-semibold tabular-nums text-[var(--text-strong)]">
              {{ loading ? '—' : analytics?.kpi.pomodoroCount }}
            </div>
            <DeltaBadge v-if="analytics" :delta="delta(analytics.kpi.pomodoroCount, analytics.kpi.prev.pomodoroCount)" />
          </div>

          <div class="kpi-card">
            <p class="text-[11px] text-[var(--text-muted)]">活跃天数</p>
            <div class="mt-1 text-[20px] font-semibold tabular-nums text-[var(--text-strong)]">
              {{ loading ? '—' : analytics?.kpi.activeDays }}
            </div>
            <DeltaBadge v-if="analytics" :delta="delta(analytics.kpi.activeDays, analytics.kpi.prev.activeDays)" />
          </div>

          <div class="kpi-card col-span-2 md:col-span-1">
            <p class="text-[11px] text-[var(--text-muted)]">最佳一天</p>
            <div class="mt-1 truncate text-[20px] font-semibold tabular-nums text-[var(--text-strong)]">
              <template v-if="analytics?.kpi.bestDay">
                {{ parseISO(analytics.kpi.bestDay.date).getMonth() + 1 }}月{{ parseISO(analytics.kpi.bestDay.date).getDate() }}日
              </template>
              <template v-else>—</template>
            </div>
            <p class="mt-1 truncate text-[11px] tabular-nums text-[var(--text-faint)]">
              {{ analytics?.kpi.bestDay ? formatDuration(analytics.kpi.bestDay.focusSeconds) : '暂无专注记录' }}
            </p>
          </div>
        </div>

        <!-- 年热力图 -->
        <section class="mt-5 rounded-[12px] border border-[var(--border)] bg-[var(--bg-surface)] px-5 py-4">
          <div class="flex items-center justify-between">
            <h3 class="text-[13px] font-semibold text-[var(--text-strong)]">过去一年</h3>
            <div class="flex rounded-[8px] border border-[var(--border)] p-[2px]">
              <button
                class="h-6 rounded-[5px] px-2.5 text-[11px] transition-colors"
                :class="yearMetric === 'completed' ? 'bg-[var(--bg-subtle)] text-[var(--text-strong)]' : 'text-[var(--text-muted)]'"
                @click="yearMetric = 'completed'"
              >
                完成数
              </button>
              <button
                class="h-6 rounded-[5px] px-2.5 text-[11px] transition-colors"
                :class="yearMetric === 'focus' ? 'bg-[var(--bg-subtle)] text-[var(--text-strong)]' : 'text-[var(--text-muted)]'"
                @click="yearMetric = 'focus'"
              >
                专注分钟
              </button>
            </div>
          </div>
          <EChart :option="yearHeatmapOption" :height="200" class="mt-2" />
        </section>

        <!-- 区间每日趋势 -->
        <section class="mt-5 rounded-[12px] border border-[var(--border)] bg-[var(--bg-surface)] px-5 py-4">
          <h3 class="text-[13px] font-semibold text-[var(--text-strong)]">每日趋势</h3>
          <EChart :option="trendOption" :height="240" class="mt-2" />
        </section>

        <!-- 时段热力图 + 项目榜 -->
        <div class="mt-5 grid gap-5 lg:grid-cols-2">
          <section class="rounded-[12px] border border-[var(--border)] bg-[var(--bg-surface)] px-5 py-4">
            <h3 class="text-[13px] font-semibold text-[var(--text-strong)]">高效时段</h3>
            <p v-if="bestSlot" class="mt-0.5 text-[11px] text-[var(--text-faint)]">
              番茄最集中在 {{ bestSlot }}
            </p>
            <EChart :option="weekdayHourOption" :height="230" class="mt-2" />
          </section>

          <section class="rounded-[12px] border border-[var(--border)] bg-[var(--bg-surface)] px-5 py-4">
            <h3 class="text-[13px] font-semibold text-[var(--text-strong)]">项目专注榜</h3>
            <p class="mt-0.5 text-[11px] text-[var(--text-faint)]">单位：小时</p>
            <EChart v-if="analytics && analytics.projects.length > 0" :option="projectRankOption" :height="230" class="mt-2" />
            <div v-else class="flex h-[230px] items-center justify-center text-[12px] text-[var(--text-faint)]">
              暂无项目专注记录
            </div>
          </section>
        </div>

        <!-- 跨模块汇总 -->
        <section class="mt-5 rounded-[12px] border border-[var(--border)] bg-[var(--bg-surface)] px-5 py-4">
          <h3 class="text-[13px] font-semibold text-[var(--text-strong)]">习惯 · 刷题 · 求职</h3>

          <div class="mt-4 grid gap-6 md:grid-cols-3">
            <!-- 习惯 -->
            <div v-if="analytics">
              <div class="flex items-center gap-1.5 text-[12px] text-[var(--text-muted)]">
                <Repeat :size="13" /> 习惯完成率
              </div>
              <p class="mt-1 text-[18px] font-semibold tabular-nums text-[var(--text-strong)]">
                {{ (analytics.habits.rate * 100).toFixed(0) }}%
              </p>
              <p class="text-[11px] text-[var(--text-faint)]">
                共打卡 {{ analytics.habits.checkins }} 次 · {{ analytics.habits.totalHabits }} 个习惯
              </p>
              <div class="mt-2.5 space-y-1.5">
                <div v-for="h in analytics.habits.items.slice(0, 5)" :key="h.id">
                  <div class="flex items-center justify-between text-[11px]">
                    <span class="flex items-center gap-1 truncate text-[var(--text-muted)]">
                      <span class="h-[6px] w-[6px] rounded-full" :style="{ background: tagColor(h.color) }" />
                      {{ h.name }}
                    </span>
                    <span class="tabular-nums text-[var(--text-faint)]">{{ h.checkins }} 天</span>
                  </div>
                  <div class="mt-1 h-[3px] overflow-hidden rounded-full bg-[var(--bg-subtle)]">
                    <div class="h-full rounded-full" :style="{ width: `${Math.min(100, h.rate * 100)}%`, background: tagColor(h.color) }" />
                  </div>
                </div>
                <p v-if="analytics.habits.items.length === 0" class="text-[11px] text-[var(--text-faint)]">还没有创建习惯</p>
              </div>
            </div>

            <!-- 刷题 -->
            <div v-if="analytics">
              <div class="flex items-center gap-1.5 text-[12px] text-[var(--text-muted)]">
                <BookOpenCheck :size="13" /> 刷题
              </div>
              <p class="mt-1 text-[18px] font-semibold tabular-nums text-[var(--text-strong)]">
                {{ analytics.problems.solved }} 题
              </p>
              <p class="text-[11px] text-[var(--text-faint)]">区间新刷题目数</p>
              <div class="mt-3 rounded-[8px] bg-[var(--bg-subtle)] px-3 py-2.5">
                <p class="text-[11px] text-[var(--text-muted)]">到期待复习</p>
                <p class="mt-0.5 text-[16px] font-semibold tabular-nums" :class="analytics.problems.dueReview > 0 ? 'text-[var(--accent)]' : 'text-[var(--text-strong)]'">
                  {{ analytics.problems.dueReview }} 题
                </p>
              </div>
            </div>

            <!-- 求职 -->
            <div v-if="analytics">
              <div class="flex items-center gap-1.5 text-[12px] text-[var(--text-muted)]">
                <Briefcase :size="13" /> 求职
              </div>
              <p class="mt-1 text-[18px] font-semibold tabular-nums text-[var(--text-strong)]">
                {{ analytics.jobs.applied }} 份
              </p>
              <p class="text-[11px] text-[var(--text-faint)]">区间新增投递</p>
              <div class="mt-2.5 flex flex-wrap gap-1.5">
                <span
                  v-for="s in analytics.jobs.byStage.filter((x) => x.count > 0)"
                  :key="s.stage"
                  class="rounded-[5px] bg-[var(--bg-subtle)] px-2 py-1 text-[10.5px] text-[var(--text-muted)]"
                >
                  {{ JOB_STAGE_LABELS[s.stage] ?? s.stage }} {{ s.count }}
                </span>
                <p v-if="analytics.jobs.byStage.every((x) => x.count === 0)" class="text-[11px] text-[var(--text-faint)]">
                  暂无投递记录
                </p>
              </div>
            </div>
          </div>
        </section>
      </template>

      <!-- ============ 周报 tab ============ -->
      <template v-else>
        <div class="mt-8 flex items-center gap-1.5">
          <button class="nav-btn" aria-label="上一周" @click="shiftWeek(-1)">
            <ChevronLeft :size="16" />
          </button>
          <button
            class="h-8 rounded-[8px] border border-[var(--control-border)] px-3 text-[12px] text-[var(--text-muted)] transition-colors duration-[var(--dur-micro)] hover:bg-[var(--bg-hover)] hover:text-[var(--text)]"
            @click="goThisWeek"
          >
            本周
          </button>
          <button class="nav-btn" aria-label="下一周" @click="shiftWeek(1)">
            <ChevronRight :size="16" />
          </button>
          <span class="ml-1.5 text-[16px] font-semibold text-[var(--text-strong)]">{{ weekTitle }}</span>
          <span v-if="weeklyEntryId" class="text-[12px] text-[var(--text-faint)]">· 已保存</span>
          <span class="flex-1"></span>
          <button
            class="h-8 rounded-[8px] border border-[var(--control-border)] bg-[var(--bg-surface)] px-3.5 text-[12px] text-[var(--text)] transition-colors duration-[var(--dur-micro)] hover:bg-[var(--bg-hover)] disabled:opacity-60"
            :disabled="generating"
            @click="generateDraft"
          >
            {{ generating ? '生成中…' : '生成草稿' }}
          </button>
        </div>

        <section class="mt-6">
          <h3 class="mb-3 text-[14px] font-semibold">周报</h3>
          <MarkdownEditor
            v-if="weeklyReady"
            :key="`weekly-${weekStartStr}-${weeklyGen}`"
            :markdown="weeklyContent"
            @change="weeklyContent = $event"
          />
          <div v-else class="space-y-1.5" aria-hidden="true">
            <div class="h-10 animate-pulse rounded-[8px] bg-[var(--bg-subtle)]"></div>
            <div class="h-40 animate-pulse rounded-[8px] bg-[var(--bg-subtle)]"></div>
          </div>
        </section>

        <div class="mt-5 flex justify-end">
          <button
            class="h-8 rounded-[8px] bg-[var(--accent)] px-5 text-[13px] font-semibold text-[var(--accent-contrast)] transition-all duration-[var(--dur-micro)] hover:bg-[var(--accent-hover)] active:scale-[0.98] disabled:opacity-60"
            :disabled="savingWeekly"
            @click="saveWeekly"
          >
            {{ savingWeekly ? '保存中…' : '保存' }}
          </button>
        </div>
      </template>
    </div>
  </div>
</template>

<style scoped>
.nav-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 32px;
  width: 32px;
  border-radius: 6px;
  color: var(--text-muted);
  transition: all 120ms var(--ease-micro);
}
.nav-btn:hover {
  background: var(--bg-hover);
  color: var(--text);
}
.nav-btn:active {
  transform: scale(0.94);
}
.kpi-card {
  border-radius: 10px;
  border: 1px solid var(--border);
  background: var(--bg-surface);
  padding: 14px 16px;
  min-width: 0;
}
</style>
