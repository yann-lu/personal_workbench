<script setup lang="ts">
import { useRouter } from 'vue-router'
import Landscape from '@/shared/ui/Landscape.vue'
import { ArrowLeft } from 'lucide-vue-next'

const router = useRouter()
</script>

<template>
  <div class="flex h-full w-full flex-col items-center justify-center bg-[var(--bg-app)] px-6 text-center">
    <Landscape class="mb-8 w-full max-w-[460px] rounded-2xl bg-[var(--sky)]" />
    <h1 class="text-3xl font-bold">404 · 找不到页面</h1>
    <p class="mt-4 text-[14px] text-[var(--text-muted)]">这个页面不存在，或已被移动。</p>
    <button
      class="mt-8 inline-flex h-10 items-center gap-2 rounded-[12px] border border-[var(--border)] bg-[var(--bg-surface)] px-4 text-[13.5px] transition-all hover:bg-[var(--bg-subtle)] active:scale-[0.97]"
      @click="router.push('/')"
    >
      <ArrowLeft :size="16" />
      返回工作台
    </button>
  </div>
</template>
