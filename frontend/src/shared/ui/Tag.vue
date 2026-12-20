<script setup lang="ts">
import { computed } from 'vue'
import type { TagColor } from '@/shared/types'

const props = withDefaults(
  defineProps<{
    color: TagColor
    label: string
    variant?: 'soft' | 'solid' | 'dot'
  }>(),
  { variant: 'soft' },
)

const cls = computed(() => {
  const c = props.color
  if (props.variant === 'solid') {
    return `background: var(--tag-${c}-solid); color:#fff`
  }
  if (props.variant === 'dot') {
    return 'background:transparent;color:var(--text)'
  }
  return `background: var(--tag-${c}-soft); color: var(--tag-${c}-text)`
})
</script>

<template>
  <span
    :title="label" class="inline-flex min-w-0 max-w-full items-center gap-1.5 h-[23px] rounded-md px-2 text-[12px] font-medium leading-none tnum"
    :style="cls"
  >
    <span
      v-if="variant === 'dot'"
      class="inline-block h-1.5 w-1.5 rounded-full"
      :style="{ background: `var(--tag-${color}-dot)` }"
    />
    <span class="truncate">{{ label }}</span>
  </span>
</template>
