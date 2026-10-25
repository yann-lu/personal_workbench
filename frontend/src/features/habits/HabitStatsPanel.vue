<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ChevronLeft, ChevronRight } from 'lucide-vue-next'
import EChart from '@/shared/ui/EChart.vue'
import { getHabitStats } from '@/entities/habit/api'
import type { HabitStats, HabitStatus } from '@/entities/habit/types'
import type { TagColor } from '@/shared/types'

const props = defineProps<{
  habitId: string
  color: TagColor
}>()

const stats = ref<HabitStats | null>(null)
const loading = ref(false)
let loaded = false

async function load(month?: string): Promise<void> {
  loading.value = true
  try {
    stats.value = await getHabitStats(props.habitId, month)
  } finally {
    loading.value = false
  }
}

defineExpose({
  activate() {
    if (!loaded) {
      loaded = true
      void load()
    }
  },
})

function shiftMonth(delta: number): void {
  if (!stats.value) return
  const [y, m] = stats.value.month.split('-').map(Number)
  const d = new Date(y, m - 1 + delta, 1)
  void load(`${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`)
}

/* ---------- 主题色 ---------- */

const accent = computed(() => `var(--tag-${props.color}-dot)`)

function cssVar(name: string): string {
  return getComputedStyle(document.documentElement).getPropertyValue(name).trim()
}

/* ---------- 强度折线（近 12 周） ---------- */

const intensityOption = computed(() => {
  const data = stats.value?.intensityTrend ?? []
  const doneDays = data.filter((d) => d.status === 'done')
  const avg = doneDays.length === 0
    ? 0
    : doneDays.reduce((s, d) => s + (d.intensity ?? 3), 0) / doneDays.length
  return {
    grid: { left: 28, right: 12, top: 24, bottom: 24 },
    tooltip: {
      trigger: 'axis',
      formatter: (params: { dataIndex: number }[]) => {
        const day = data[params[0].dataIndex]
        if (!day || day.status !== 'done') return ''
        return `${day.date}<br/>强度 ${day.intensity ?? '-'}`
      },
    },
    xAxis: {
      type: 'category',
      data: data.map((d) => d.date),
      axisLabel: { show: false },
      axisTick: { show: false },
      axisLine: { lineStyle: { color: cssVar('--border') } },
    },
    yAxis: {
      type: 'value',
      min: 0,
      max: 5,
      interval: 1,
      axisLabel: { color: cssVar('--text-faint'), fontSize: 11 },
      splitLine: { lineStyle: { color: cssVar('--border') } },
    },
    series: [
      {
        type: 'line',
        data: data.map((d) => (d.status === 'done' ? d.intensity ?? 3 : null)),
        connectNulls: true,
        smooth: 0.3,
        symbol: 'circle',
        symbolSize: 5,
        lineStyle: { width: 2, color: accent.value },
        itemStyle: { color: accent.value },
        markLine: {
          silent: true,
          symbol: 'none',
          lineStyle: { type: 'dashed', color: cssVar('--text-faint') },
          label: { formatter: `均值 ${avg.toFixed(1)}`, fontSize: 10, color: cssVar('--text-muted') },
          data: [{ yAxis: Number(avg.toFixed(2)) }],
        },
      },
    ],
  }
})

/* ---------- 周几频率 ---------- */

const WEEKDAY_LABELS = ['一', '二', '三', '四', '五', '六', '日']

const weekdayOption = computed(() => {
  const items = stats.value?.weekdayFreq ?? []
  return {
    grid: { left: 32, right: 12, top: 24, bottom: 24 },
    tooltip: {
      trigger: 'axis',
      formatter: (params: { dataIndex: number }[]) => {
        const item = items[params[0].dataIndex]
        if (!item) return ''
        return `周${WEEKDAY_LABELS[item.weekday - 1]}<br/>完成 ${item.done} 次 · 跳过 ${item.skip} 次<br/>完成率 ${(item.rate * 100).toFixed(0)}%`
      },
    },
    xAxis: {
      type: 'category',
      data: items.map((i) => WEEKDAY_LABELS[i.weekday - 1]),
      axisLabel: { color: cssVar('--text-muted'), fontSize: 11 },
      axisTick: { show: false },
      axisLine: { lineStyle: { color: cssVar('--border') } },
    },
    yAxis: {
      type: 'value',
      max: 1,
      axisLabel: {
        color: cssVar('--text-faint'),
        fontSize: 11,
        formatter: (v: number) => `${v * 100}%`,
      },
      splitLine: { lineStyle: { color: cssVar('--border') } },
    },
    series: [
      {
        type: 'bar',
        data: items.map((i) => Number(i.rate.toFixed(3))),
        barWidth: '55%',
        itemStyle: { color: accent.value, borderRadius: [3, 3, 0, 0], opacity: 0.85 },
      },
    ],
  }
})

/* ---------- 月历矩阵 ---------- */

function matrixClass(status: HabitStatus | null): string {
  if (status === 'done') return 'hb-done'
  if (status === 'skip') return 'hb-skip'
  return ''
}

const matrixTitle = computed(() => {
  if (!stats.value) return ''
  const [y, m] = stats.value.month.split('-')
  return `${y} 年 ${Number(m)} 月`
})

watch(
  () => props.color,
  () => {
    /* 主题色变化时图表通过 computed 重算，此处占位保证响应式 */
  },
)
</script>

<template>
  <div class="hb-panel">
    <div v-if="loading && !stats" class="hb-loading">统计加载中…</div>

    <template v-else-if="stats">
      <!-- 概览数字 -->
      <div class="hb-kpis">
        <div class="hb-kpi">
          <span class="hb-kpi-value">{{ stats.streak }}</span>
          <span class="hb-kpi-label">当前连击</span>
        </div>
        <div class="hb-kpi">
          <span class="hb-kpi-value">{{ stats.bestStreak }}</span>
          <span class="hb-kpi-label">最长连击</span>
        </div>
        <div class="hb-kpi">
          <span class="hb-kpi-value">{{ stats.totalDone }}</span>
          <span class="hb-kpi-label">累计完成</span>
        </div>
        <div class="hb-kpi">
          <span class="hb-kpi-value">{{ stats.totalSkip }}</span>
          <span class="hb-kpi-label">累计跳过</span>
        </div>
      </div>

      <!-- 强度折线 -->
      <section class="hb-section">
        <h4>强度趋势 · 近 12 周</h4>
        <EChart :option="intensityOption" :height="180" />
      </section>

      <!-- 周几频率 -->
      <section class="hb-section">
        <h4>周几完成率</h4>
        <EChart :option="weekdayOption" :height="180" />
      </section>

      <!-- 月历矩阵 -->
      <section class="hb-section">
        <div class="hb-month-head">
          <h4>月历</h4>
          <div class="hb-month-nav">
            <button type="button" aria-label="上个月" @click="shiftMonth(-1)">
              <ChevronLeft :size="14" />
            </button>
            <span>{{ matrixTitle }}</span>
            <button type="button" aria-label="下个月" @click="shiftMonth(1)">
              <ChevronRight :size="14" />
            </button>
          </div>
        </div>
        <div class="hb-calendar">
          <span v-for="label in WEEKDAY_LABELS" :key="label" class="hb-cal-weekday">{{ label }}</span>
          <template v-for="(week, wi) in stats.monthMatrix" :key="wi">
            <span
              v-for="cell in week.days"
              :key="cell.date"
              class="hb-cal-cell"
              :class="[matrixClass(cell.status), cell.inMonth ? '' : 'hb-out']"
              :title="`${cell.date}${cell.status === 'done' ? ` · 强度 ${cell.intensity ?? '-'}` : cell.status === 'skip' ? ' · 跳过' : ''}`"
            >
              {{ Number(cell.date.slice(8)) }}
            </span>
          </template>
        </div>
      </section>
    </template>
  </div>
</template>

<style scoped>
.hb-panel {
  margin-top: 12px;
  border-top: 1px solid var(--border);
  padding-top: 14px;
}

.hb-loading {
  padding: 24px 0;
  text-align: center;
  font-size: 12px;
  color: var(--text-faint);
}

.hb-kpis {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 8px;
}

.hb-kpi {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
  padding: 10px 4px;
  border-radius: 8px;
  background: var(--bg-subtle);
}

.hb-kpi-value {
  font-size: 20px;
  font-weight: 650;
  line-height: 1.2;
  color: var(--text-strong);
  font-variant-numeric: tabular-nums;
}

.hb-kpi-label {
  font-size: 11px;
  color: var(--text-muted);
}

.hb-section {
  margin-top: 16px;
}

.hb-section h4 {
  margin: 0 0 8px;
  font-size: 12px;
  font-weight: 600;
  color: var(--text-muted);
}

.hb-month-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.hb-month-nav {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--text-muted);
}

.hb-month-nav button {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 24px;
  width: 24px;
  border-radius: 6px;
  color: var(--text-muted);
}

.hb-month-nav button:hover {
  background: var(--bg-hover);
  color: var(--text-strong);
}

.hb-calendar {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  gap: 4px;
}

.hb-cal-weekday {
  padding: 2px 0;
  text-align: center;
  font-size: 11px;
  color: var(--text-faint);
}

.hb-cal-cell {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 30px;
  border-radius: 6px;
  font-size: 12px;
  color: var(--text-muted);
  background: var(--bg-subtle);
  font-variant-numeric: tabular-nums;
}

.hb-cal-cell.hb-done {
  background: v-bind(accent);
  color: #fff;
  font-weight: 600;
}

.hb-cal-cell.hb-skip {
  background: transparent;
  border: 1px dashed var(--border-strong);
  color: var(--text-faint);
}

.hb-cal-cell.hb-out {
  opacity: 0.35;
}
</style>
