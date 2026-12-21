<script setup lang="ts">
import { Inbox, SearchX, CheckCheck } from 'lucide-vue-next'
withDefaults(
  defineProps<{
    title: string
    hint?: string
    cta?: string
    /** empty: 首次无数据；filter: 筛选无结果；done: 已清空的达成态 */
    variant?: 'empty' | 'filter' | 'done'
  }>(),
  { variant: 'empty' },
)
const emit = defineEmits<{ action: [] }>()
</script>

<template>
  <div class="panel flex w-full flex-col items-center text-center">
    <div class="mt-5 mb-4 grid size-12 place-items-center rounded-2xl bg-accent-soft text-accent">
      <component :is="variant === 'filter' ? SearchX : variant === 'done' ? CheckCheck : Inbox" :size="23" />
    </div>
    <h3 class="text-[14px] font-semibold text-[var(--text-strong)]">{{ title }}</h3>
    <p v-if="hint" class="mt-1 mb-3 max-w-[32em] text-[13px] leading-relaxed text-[var(--text-muted)]">{{ hint }}</p>
    <button
      v-if="cta"
      class="mt-3 inline-flex h-8 items-center rounded-[8px] bg-[var(--accent)] px-3.5 text-[13px] font-semibold text-[var(--accent-contrast)] transition-transform duration-[var(--dur-micro)] ease-[var(--ease-micro)] hover:bg-[var(--accent-hover)] active:scale-[0.98]"
      @click="emit('action')"
    >
      {{ cta }}
    </button>
    <slot /><div class="h-4" />
  </div>
</template>
