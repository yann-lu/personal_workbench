<script setup lang="ts">
import FloatLayer from './FloatLayer.vue'

withDefaults(
  defineProps<{
    open: boolean
    placement?: 'bottom-start' | 'bottom-end' | 'bottom' | 'top-start' | 'top-end' | 'top' | 'right-start'
    width?: number | string
  }>(),
  { placement: 'bottom-start' },
)
const emit = defineEmits<{ close: [] }>()
</script>

<template>
  <FloatLayer
    :open="open"
    :placement="placement"
    :width="width"
    @close="emit('close')"
  >
    <template #trigger>
      <slot name="trigger" />
    </template>
    <div
      class="rounded-[14px] border border-[var(--border)] bg-[var(--bg-surface)] shadow-[var(--shadow-pop)] p-1.5"
    >
      <slot />
    </div>
  </FloatLayer>
</template>
