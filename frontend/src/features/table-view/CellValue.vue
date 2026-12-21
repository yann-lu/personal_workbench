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
  <span class="flex min-w-0 max-w-full items-center gap-1 overflow-hidden">
    <template v-if="field.type === 'select' || field.type === 'multi_select'">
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
    <span v-else :title="String(value ?? '')" class="truncate">{{ value as string }}</span>
    <Repeat
      v-if="isTitle && repeatRule"
      :size="13"
      class="shrink-0 text-[var(--text-faint)]"
      :title="repeatTip"
    />
  </span>
</template>
