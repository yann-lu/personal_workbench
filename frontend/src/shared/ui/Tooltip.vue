<script setup lang="ts">
import { ref } from 'vue'
import FloatLayer from './FloatLayer.vue'

defineProps<{ text: string; side?: 'top' | 'bottom' }>()
const open = ref(false)

function show() {
  open.value = true
}
function hide() {
  open.value = false
}
</script>

<template>
  <FloatLayer :open="open" placement="top" :offset="7">
    <template #trigger>
      <span class="contents" @mouseenter="show" @mouseleave="hide">
        <slot />
      </span>
    </template>
    <div
      class="rounded-[8px] bg-[var(--text-strong)] px-2 py-1 text-[12px] text-[var(--bg-app)] whitespace-nowrap shadow-[var(--shadow-soft)] pointer-events-none"
    >
      {{ text }}
    </div>
  </FloatLayer>
</template>
