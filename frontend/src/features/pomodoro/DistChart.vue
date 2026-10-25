<script setup lang="ts">
import { computed } from 'vue'

const props = withDefaults(
  defineProps<{
    /** key 仅作 v-for 识别；label 为柱下标签；seconds/count 用于归一化与 hover 说明 */
    items: { key: number; label: string; seconds: number; count: number }[]
    formatDuration: (seconds: number) => string
    /** 柱下标签标注间隔（1=全部标注） */
    labelEvery?: number
    /** 绘图区高度（px） */
    height?: number
  }>(),
  { labelEvery: 1, height: 96 },
)

/** 最高柱实心、其余弱化，一眼看出峰值时段 */
const maxSeconds = computed(() => Math.max(1, ...props.items.map((i) => i.seconds)))

function barStyle(item: { seconds: number }): Record<string, string> {
  if (item.seconds <= 0) return { height: '2px', background: 'var(--border-strong)' }
  const pct = Math.max(4, Math.round((item.seconds / maxSeconds.value) * 100))
  return { height: `${pct}%`, background: 'var(--accent)' }
}

function barTitle(item: { label: string; seconds: number; count: number }): string {
  return `${item.label} · ${props.formatDuration(item.seconds)} · ${item.count} 次`
}

function showLabel(index: number): boolean {
  return index % props.labelEvery === 0 || index === props.items.length - 1
}
</script>

<template>
  <div class="flex items-end gap-[4px]">
    <div v-for="(item, index) in items" :key="item.key" class="flex min-w-0 flex-1 flex-col items-center">
      <div
        class="flex w-full cursor-default items-end justify-center"
        :style="{ height: `${height}px` }"
        role="img"
        :aria-label="barTitle(item)"
        :title="barTitle(item)"
      >
        <div
          class="w-[62%] max-w-[26px] rounded-t-[3px] transition-all duration-[var(--dur-micro)] ease-[var(--ease-micro)]"
          :class="item.seconds > 0 && item.seconds < maxSeconds ? 'opacity-40' : ''"
          :style="barStyle(item)"
        />
      </div>
      <span class="tnum mt-1.5 h-[15px] max-w-full truncate text-[11px] leading-[15px] text-[var(--text-faint)]">
        {{ showLabel(index) ? item.label : '' }}
      </span>
    </div>
  </div>
</template>
