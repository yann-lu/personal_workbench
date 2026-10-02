<script setup lang="ts">
withDefaults(
  defineProps<{ title: string; hint?: string; cta?: string; variant?: 'empty' | 'filter' }>(),
  { variant: 'empty' },
)
const emit = defineEmits<{ action: [] }>()
</script>

<template>
  <div class="flex h-full w-full items-center justify-center p-10">
    <div class="flex flex-col items-center text-center max-w-[380px] anim-view">
      <svg width="148" height="112" viewBox="0 0 148 112" fill="none" class="mb-6">
        <defs>
          <linearGradient id="esg" x1="0" y1="0" x2="1" y2="1">
            <stop offset="0%" stop-color="var(--accent)" stop-opacity="0.16" />
            <stop offset="100%" stop-color="var(--accent)" stop-opacity="0.02" />
          </linearGradient>
        </defs>
        <rect x="14" y="26" width="120" height="72" rx="14" fill="url(#esg)" stroke="var(--border)" />
        <line x1="34" y1="48" x2="84" y2="48" stroke="var(--text-faint)" stroke-width="2.4" stroke-linecap="round">
          <animate attributeName="x2" values="84;104;84" dur="3.6s" repeatCount="indefinite" />
        </line>
        <line x1="34" y1="64" x2="112" y2="64" stroke="var(--border-strong)" stroke-width="2.4" stroke-linecap="round" />
        <line x1="34" y1="80" x2="70" y2="80" stroke="var(--text-faint)" stroke-width="2.4" stroke-linecap="round" />
        <circle v-if="variant === 'filter'" cx="112" cy="38" r="13" fill="var(--bg-surface)" stroke="var(--accent)" stroke-width="2" />
        <path v-if="variant === 'filter'" d="M106 38l4 4 8-8" stroke="var(--accent)" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" fill="none" />
      </svg>
      <h3 class="font-display text-[24px] mb-1.5" style="font-weight:500">{{ title }}</h3>
      <p v-if="hint" class="text-[13.5px] text-[var(--text-muted)] mb-5 leading-relaxed">{{ hint }}</p>
      <button
        v-if="cta"
        class="h-9 rounded-[10px] bg-[var(--accent)] text-[var(--accent-contrast)] px-4 text-[13px] font-medium transition-all active:scale-[0.97] hover:bg-[var(--accent-hover)]"
        @click="emit('action')"
      >
        {{ cta }}
      </button>
      <slot />
    </div>
  </div>
</template>
