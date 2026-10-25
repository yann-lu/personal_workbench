<script setup lang="ts">
import { ref } from 'vue'
import TimerPanel from './TimerPanel.vue'
import PomodoroStats from './PomodoroStats.vue'

type Tab = 'stats' | 'focus'

const tabs: { key: Tab; label: string }[] = [
  { key: 'stats', label: '统计' },
  { key: 'focus', label: '专注' },
]

// 默认进统计：进来先看今天的专注概况，要开始计时再切到专注
const activeTab = ref<Tab>('stats')
</script>

<template>
  <div class="h-full overflow-y-auto">
    <div class="anim-view flex min-h-full w-full flex-col items-center px-4 py-8 md:px-6">
      <!-- 页内 tab：统计 / 专注（分段控件底为 fill，选中段为 surface） -->
      <div class="inline-flex rounded-[8px] bg-[var(--bg-subtle)] p-1">
        <button
          v-for="tab in tabs"
          :key="tab.key"
          class="h-8 rounded-[8px] px-6 text-[13px] font-normal transition-colors duration-[var(--dur-micro)] ease-[var(--ease-micro)]"
          :class="
            activeTab === tab.key
              ? 'bg-[var(--bg-surface)] font-semibold text-[var(--text-strong)]'
              : 'text-[var(--text-muted)] hover:text-[var(--text)]'
          "
          @click="activeTab = tab.key"
        >
          {{ tab.label }}
        </button>
      </div>

      <!-- 统计 tab：汇总 / 趋势 / 任务 Top / 明细（挂载时拉取数据），全宽铺开 -->
      <PomodoroStats v-if="activeTab === 'stats'" class="mt-6 w-full" />

      <!-- 专注 tab：计时器（restoreFromServer 已由 main.ts 路由守卫调用，这里只消费 store），计时环保持居中 -->
      <TimerPanel v-else class="mt-10 w-full" />
    </div>
  </div>
</template>
