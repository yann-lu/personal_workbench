<script setup lang="ts">
import { computed } from 'vue'
import { format } from 'date-fns'
import { Repeat } from 'lucide-vue-next'
import type { Field, FieldValue } from '@/shared/types'
import Tag from '@/shared/ui/Tag.vue'
import { findOption, isEmptyValue } from '@/shared/lib/values'

const props = defineProps<{
  field: Field
  value: FieldValue | undefined
  /** 专注虚拟列（type==='focus'）渲染所需：行任务 id 与项目维度专注汇总 */
  taskId?: string
  focusSummary?: Record<string, { seconds: number; count: number }>
  /** 标题列重复图标所需：任务重复规则（仅 title 列调用方传入，BoardView 等可不传） */
  repeatRule?: string | null
}>()

const formatted = computed(() => {
  if (isEmptyValue(props.value)) return ''
  if (props.field.type === 'date') {
    const d = new Date(String(props.value))
    return Number.isNaN(d.getTime()) ? '' : format(d, 'yyyy/MM/dd')
  }
  if (props.field.type === 'number') {
    return typeof props.value === 'number' ? props.value.toString() : String(props.value)
  }
  return null
})

/** 紧凑时长："2h 35m" / "35m" / "<1m" */
function compactDuration(totalSeconds: number): string {
  const totalMinutes = Math.floor(Math.max(0, totalSeconds) / 60)
  if (totalMinutes < 1) return '<1m'
  const hours = Math.floor(totalMinutes / 60)
  const restMinutes = totalMinutes % 60
  if (hours === 0) return `${restMinutes}m`
  return restMinutes === 0 ? `${hours}h` : `${hours}h ${restMinutes}m`
}

const focusText = computed(() => {
  if (props.field.type !== 'focus') return ''
  const summary = props.taskId ? props.focusSummary?.[props.taskId] : undefined
  if (!summary || summary.seconds <= 0) return '—'
  return compactDuration(summary.seconds)
})

const optionIds = computed(() => (Array.isArray(props.value) ? props.value : props.value ? [String(props.value)] : []))

/* ---------- repeat icon（title 列） ---------- */
const REPEAT_LABELS: Record<string, string> = { daily: '每天', weekly: '每周', monthly: '每月' }

const isTitle = computed(() => props.field.isBuiltin && props.field.name === 'title')

const repeatTip = computed(() => {
  const label = props.repeatRule ? REPEAT_LABELS[props.repeatRule] : undefined
  return label ? `${label}重复` : undefined
})
</script>

<template>
  <span class="flex min-w-0 items-center gap-1">
    <span
      v-if="field.type === 'focus'"
      class="truncate tnum"
      :class="focusText === '—' ? 'text-[var(--text-faint)]' : 'text-[var(--text-muted)]'"
    >{{ focusText }}</span>
    <template v-else-if="field.type === 'select' || field.type === 'multi_select'">
      <template v-for="id in optionIds" :key="id">
        <Tag
          v-if="findOption(field, id)"
          :color="findOption(field, id)!.color"
          :label="findOption(field, id)!.name"
        />
      </template>
    </template>
    <span
      v-else-if="formatted !== null"
      class="truncate tnum"
      :class="field.type === 'date' ? 'text-[12.5px]' : ''"
    >{{ formatted }}</span>
    <span v-else class="truncate">{{ value as string }}</span>
    <Repeat
      v-if="isTitle && repeatRule"
      :size="13"
      class="shrink-0 text-[var(--text-faint)]"
      :title="repeatTip"
    />
  </span>
</template>
