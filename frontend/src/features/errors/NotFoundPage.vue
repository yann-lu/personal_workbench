<script setup lang="ts">
import { useRouter } from 'vue-router'
import { ArrowLeft } from 'lucide-vue-next'

const router = useRouter()
</script>

<template>
  <div class="flex h-full w-full flex-col items-center justify-center bg-[var(--bg-app)] px-6 text-center">
    <div class="relative">
      <h1 class="font-display text-[132px] leading-none" style="font-weight:500">
        4<span class="inline-block w-[0.28em] h-[0.92em] translate-y-[0.06em] rounded-[3px] align-middle" style="background:var(--accent);animation:blink-caret 1.1s step-end infinite" />4
      </h1>
    </div>
    <p class="mt-4 text-[14px] text-[var(--text-muted)]">这个页面不存在，或已被移动。</p>
    <button
      class="mt-8 inline-flex h-10 items-center gap-2 rounded-[10px] border border-[var(--border)] bg-[var(--bg-surface)] px-4 text-[13.5px] transition-all hover:bg-[var(--bg-subtle)] active:scale-[0.97]"
      @click="router.push('/')"
    >
      <ArrowLeft :size="16" />
      返回工作台
    </button>
  </div>
</template>
