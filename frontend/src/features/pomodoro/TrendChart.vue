<script setup lang="ts">
import { computed } from 'vue'
import type { PomodoroDailyStat } from '@/entities/pomodoro/types'

const props = defineProps<{
  daily: PomodoroDailyStat[]
  /** 时长格式化（与页面汇总同一口径，由父组件传入） */
  formatDuration: (seconds: number) => string
}>()

const CHART_HEIGHT = 110
/** 按天展示的天数上限：超过则按周聚合 */
const DAILY_MAX = 31
/** 按周展示的天数上限：超过则按月聚合 */
const WEEKLY_MAX = 120
/** 按天展示时日期标签稀疏标注间隔 */
const LABEL_EVERY = 3

interface Bucket {
  key: string
  /** 柱下短标签 */
  label: string
  /** hover 完整说明 */
  title: string
  seconds: number
  count: number
  /** 仅按天粒度弱化非今天柱；周/月聚合不强调某一天 */
  dim: boolean
}

function pad2(n: number): string {
  return String(n).padStart(2, '0')
}

function monthDay(date: string): string {
  const [, month, day] = date.split('-')
  return `${Number(month)}/${Number(day)}`
}

/** 所在周的周一日期（本地时区即可：daily 已按天聚合，无跨时区歧义） */
function mondayOf(date: string): string {
  const d = new Date(`${date}T00:00:00`)
  d.setDate(d.getDate() - ((d.getDay() + 6) % 7))
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}`
}

// 后端 daily 按 Asia/Shanghai 归属生成，数组最后一条即"今天"；
// 不用浏览器本地日期判定，避免与后端时区错位
const todayKey = computed(() => props.daily[props.daily.length - 1]?.date ?? '')

const buckets = computed<Bucket[]>(() => {
  const daily = props.daily
  if (daily.length === 0) return []
  if (daily.length <= DAILY_MAX) {
    return daily.map((item) => ({
      key: item.date,
      label: monthDay(item.date),
      title: `${item.date} · ${props.formatDuration(item.seconds)} · ${item.count} 次`,
      seconds: item.seconds,
      count: item.count,
      dim: item.date !== todayKey.value,
    }))
  }
  if (daily.length <= WEEKLY_MAX) return aggregate(daily, mondayOf, 'week')
  return aggregate(daily, (date) => date.slice(0, 7), 'month')
})

const maxSeconds = computed(() => Math.max(1, ...buckets.value.map((b) => b.seconds)))

/** 把逐日序列按 key 连续归桶（周=周一日期 / 月=yyyy-MM），桶内时间升序 */
function aggregate(
  daily: PomodoroDailyStat[],
  keyOf: (date: string) => string,
  granularity: 'week' | 'month',
): Bucket[] {
  const result: Bucket[] = []
  let current: { key: string; first: string; last: string; seconds: number; count: number } | null = null
  for (const item of daily) {
    const key = keyOf(item.date)
    if (current == null || current.key !== key) {
      if (current) result.push(toBucket(current, granularity))
      current = { key, first: item.date, last: item.date, seconds: 0, count: 0 }
    }
    current.last = item.date
    current.seconds += item.seconds
    current.count += item.count
  }
  if (current) result.push(toBucket(current, granularity))
  return result
}

function toBucket(
  agg: { key: string; first: string; last: string; seconds: number; count: number },
  granularity: 'week' | 'month',
): Bucket {
  if (granularity === 'week') {
    return {
      key: agg.key,
      label: monthDay(agg.first),
      title: `${agg.first} ~ ${agg.last} · ${props.formatDuration(agg.seconds)} · ${agg.count} 次`,
      seconds: agg.seconds,
      count: agg.count,
      dim: false,
    }
  }
  const [year, month] = agg.key.split('-')
  const crossesYears = new Set(props.daily.map((d) => d.date.slice(0, 4))).size > 1
  return {
    key: agg.key,
    label: crossesYears && month === '01' ? `${year}年` : `${Number(month)}月`,
    title: `${agg.first} ~ ${agg.last} · ${props.formatDuration(agg.seconds)} · ${agg.count} 次`,
    seconds: agg.seconds,
    count: agg.count,
    dim: false,
  }
}

/** 按天时稀疏标注；周/月每根都标 */
function showLabel(index: number): boolean {
  if (props.daily.length <= DAILY_MAX) {
    return index % LABEL_EVERY === 0 || index === buckets.value.length - 1
  }
  return true
}

/** 柱高按秒数归一化；0 秒的桶落 2px 基线点 */
function barStyle(bucket: Bucket): Record<string, string> {
  if (bucket.seconds <= 0) return { height: '2px', background: 'var(--border-strong)' }
  const pct = Math.max(4, Math.round((bucket.seconds / maxSeconds.value) * 100))
  return { height: `${pct}%`, background: 'var(--accent)' }
}
</script>

<template>
  <div v-if="buckets.length === 0" class="py-3 text-[13px] text-[var(--text-muted)]">暂无趋势数据。</div>
  <div v-else class="flex items-end gap-[6px]">
    <div v-for="(bucket, index) in buckets" :key="bucket.key" class="flex min-w-0 flex-1 flex-col items-center">
      <!-- hover 数值用原生 title（无障碍同时给 role=img + aria-label） -->
      <div
        class="flex w-full cursor-default items-end justify-center"
        :style="{ height: `${CHART_HEIGHT}px` }"
        role="img"
        :aria-label="bucket.title"
        :title="bucket.title"
      >
        <div
          class="w-[62%] max-w-[28px] rounded-t-[3px] transition-all duration-[var(--dur-micro)] ease-[var(--ease-micro)]"
          :class="bucket.dim ? 'opacity-40' : ''"
          :style="barStyle(bucket)"
        />
      </div>
      <span class="tnum mt-1.5 h-[15px] max-w-full truncate text-[11px] leading-[15px] text-[var(--text-faint)]">
        {{ showLabel(index) ? bucket.label : '' }}
      </span>
    </div>
  </div>
</template>
