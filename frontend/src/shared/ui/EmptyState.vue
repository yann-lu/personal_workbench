<script setup lang="ts">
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
  <!-- 空态是列表里的一句状态，不占满视口、不画装饰插画 -->
  <div class="w-full px-1 py-6">
    <h3 class="text-[14px] font-semibold text-[var(--text-strong)]">{{ title }}</h3>
    <p v-if="hint" class="mt-1 max-w-[42em] text-[13px] leading-relaxed text-[var(--text-muted)]">{{ hint }}</p>
    <button
      v-if="cta"
      class="mt-3 inline-flex h-8 items-center rounded-[8px] bg-[var(--accent)] px-3.5 text-[13px] font-semibold text-[var(--accent-contrast)] transition-transform duration-[var(--dur-micro)] ease-[var(--ease-micro)] hover:bg-[var(--accent-hover)] active:scale-[0.98]"
      @click="emit('action')"
    >
      {{ cta }}
    </button>
    <slot />
  </div>
</template>
