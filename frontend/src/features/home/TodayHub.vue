<script setup lang="ts">
import { useRouter } from 'vue-router'
import { CalendarDays, Sparkles } from 'lucide-vue-next'
import TodayQuickAdd from '@/features/today/TodayQuickAdd.vue'
import TodayTaskList from '@/features/today/TodayTaskList.vue'

const router = useRouter()

const dateLabel = new Intl.DateTimeFormat('zh-CN', {
  month: 'long',
  day: 'numeric',
  weekday: 'long',
}).format(new Date())
</script>

<template>
  <div class="h-full overflow-y-auto">
    <div class="focus-home anim-view">
      <header class="focus-head">
        <div>
          <p class="focus-date"><CalendarDays :size="14" />{{ dateLabel }}</p>
          <h1>今天</h1>
        </div>
        <button type="button" class="assistant-entry" @click="router.push('/assistant')">
          <Sparkles :size="14" />排查助手
        </button>
      </header>

      <TodayQuickAdd />
      <TodayTaskList mode="home" />
    </div>
  </div>
</template>

<style scoped>
.focus-home {
  width: 100%;
  max-width: 920px;
  margin-inline: auto;
  padding: 30px clamp(16px, 4vw, 44px) 80px;
}
.focus-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 18px;
}
.focus-date {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--text-muted);
  font-size: 11.5px;
  font-weight: 600;
}
.focus-head h1 {
  margin-top: 3px;
  color: var(--text-strong);
  font-family: 'Iowan Old Style', 'Songti SC', 'STSong', 'Noto Serif CJK SC', serif;
  font-size: clamp(30px, 4vw, 40px);
  font-weight: 650;
  line-height: 1.1;
}
.assistant-entry {
  display: inline-flex;
  height: 34px;
  flex: none;
  align-items: center;
  gap: 6px;
  padding: 0 11px;
  border: 1px solid var(--border);
  border-radius: 9px;
  background: var(--bg-surface);
  color: var(--text-muted);
  font-size: 12px;
  font-weight: 600;
}
.assistant-entry:hover {
  border-color: var(--border-strong);
  color: var(--accent);
}
@media (max-width: 560px) {
  .focus-home {
    padding: 22px 14px 88px;
  }
  .focus-head {
    align-items: center;
    margin-bottom: 14px;
  }
  .assistant-entry {
    height: 32px;
    padding: 0 9px;
  }
}
</style>
