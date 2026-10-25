<script setup lang="ts">
defineProps<{ label: string; value: string; hint?: string }>()
</script>

<template>
  <div class="rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)] px-4 py-3.5">
    <p class="text-[12px] leading-none text-[var(--text-muted)]">{{ label }}</p>
    <p class="tnum mt-2.5 text-[22px] font-bold leading-none text-[var(--text-strong)]">
      {{ value }}
    </p>
    <p v-if="hint" class="tnum mt-1.5 text-[11px] leading-none text-[var(--text-faint)]">{{ hint }}</p>
  </div>
</template>
