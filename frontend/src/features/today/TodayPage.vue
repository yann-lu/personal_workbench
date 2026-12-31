<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { CalendarDays, CheckCircle2, ChevronRight, Clock3, RefreshCw } from 'lucide-vue-next'
import { fetchTodayPlan } from '@/entities/plan/api'
import type { TodayPlanData } from '@/entities/plan/types'
import TodayQuickAdd from './TodayQuickAdd.vue'
import TodayTaskList from './TodayTaskList.vue'

const router = useRouter()
const plan = ref<TodayPlanData | null>(null)
const planLoading = ref(true)
const planFailed = ref(false)
const planOpen = ref(false)

const dateLabel = new Intl.DateTimeFormat('zh-CN', {
  month: 'long',
  day: 'numeric',
  weekday: 'long',
}).format(new Date())

async function loadPlan(): Promise<void> {
  planLoading.value = true
  planFailed.value = false
  try {
    plan.value = await fetchTodayPlan()
  } catch {
    planFailed.value = true
  } finally {
    planLoading.value = false
  }
}

onMounted(loadPlan)
</script>

<template>
  <div class="h-full overflow-y-auto">
    <div class="today-work-page anim-view">
      <header class="today-work-head">
        <div>
          <p class="eyebrow"><CalendarDays :size="14" />{{ dateLabel }}</p>
          <h1>今天要做的事</h1>
        </div>
      </header>

      <TodayQuickAdd />
      <TodayTaskList mode="work" />

      <section class="plan-panel" aria-label="原有每日计划">
        <button
          type="button"
          class="plan-toggle"
          :aria-expanded="planOpen"
          @click="planOpen = !planOpen"
        >
          <span><Clock3 :size="15" /><strong>原有每日计划</strong></span>
          <span><ChevronRight :size="14" :class="{ open: planOpen }" />{{ planOpen ? '收起' : '展开' }}</span>
        </button>

        <div v-if="planOpen" class="plan-body">
          <p class="plan-copy">
            计划仍由原有提醒服务生成，只挑选项目任务并设置截止日期，不包含无项目独立任务。
          </p>
          <button class="plan-refresh" :disabled="planLoading" @click="loadPlan">
            <RefreshCw :size="13" :class="{ spin: planLoading }" />重新读取
          </button>
          <p v-if="planFailed" class="plan-alert" role="alert">
            今日计划读取失败，不影响上方任务的创建和处理。
          </p>
          <div v-else-if="planLoading" class="plan-empty">正在读取今日计划…</div>
          <template v-else-if="plan?.morning">
            <div v-if="plan.morning.content.picks.length" class="plan-list">
              <button
                v-for="pick in plan.morning.content.picks"
                :key="pick.taskId"
                class="plan-row"
                @click="router.push(`/p/${pick.projectId}/task/${pick.taskId}`)"
              >
                <span class="plan-check"><CheckCircle2 :size="15" /></span>
                <span class="min-w-0 flex-1">
                  <span class="plan-title">{{ pick.title }}</span>
                  <span class="plan-meta">{{ pick.projectName }} · {{ pick.reason }}</span>
                </span>
              </button>
            </div>
            <p v-else class="plan-empty">今日计划已生成，但没有挑中可推进的项目任务。</p>
            <div v-if="plan.evening" class="evening-note">
              <strong>晚间聚焦</strong>
              <span v-if="plan.evening.content.focus">
                {{ plan.evening.content.focus.title }} · {{ plan.evening.content.focus.projectName }}
              </span>
              <span v-else>{{ plan.evening.content.allDone ? '今日到期任务均已完成' : '暂无明确聚焦项' }}</span>
            </div>
          </template>
          <div v-else class="plan-empty">
            <span>今日计划尚未生成。原有计划开关关闭或定时任务尚未运行时，这里会准确保持为空。</span>
            <button class="inline-link" @click="router.push('/settings')">查看设置</button>
          </div>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.today-work-page {
  width: 100%;
  max-width: 960px;
  margin-inline: auto;
  padding: 26px clamp(16px, 3vw, 38px) 70px;
}
.today-work-head {
  margin-bottom: 16px;
}
.eyebrow {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--text-muted);
  font-size: 11.5px;
  font-weight: 600;
}
.today-work-head h1 {
  margin-top: 3px;
  color: var(--text-strong);
  font-family: 'Iowan Old Style', 'Songti SC', 'STSong', 'Noto Serif CJK SC', serif;
  font-size: clamp(26px, 3vw, 34px);
  font-weight: 650;
}
.plan-panel {
  margin-top: 14px;
  border: 1px solid var(--border);
  border-radius: 12px;
  background: var(--bg-surface);
}
.plan-toggle {
  display: flex;
  width: 100%;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 43px;
  padding: 0 14px;
  color: var(--text-muted);
  font-size: 11.5px;
}
.plan-toggle > span {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}
.plan-toggle strong {
  color: var(--text);
  font-size: 12px;
  font-weight: 650;
}
.plan-toggle > span:last-child {
  color: var(--text-faint);
  font-size: 10.5px;
}
.plan-toggle svg {
  transition: transform 140ms ease;
}
.plan-toggle svg.open {
  transform: rotate(90deg);
}
.plan-body {
  padding: 0 15px 14px;
  border-top: 1px solid var(--border);
}
.plan-copy {
  padding-top: 10px;
  color: var(--text-muted);
  font-size: 11px;
  line-height: 1.55;
}
.plan-refresh {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin-top: 7px;
  color: var(--text-muted);
  font-size: 11px;
}
.plan-refresh:hover {
  color: var(--accent);
}
.spin {
  animation: spin 800ms linear infinite;
}
@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}
.plan-list {
  display: grid;
  margin-top: 5px;
}
.plan-row {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 9px 0;
  border-bottom: 1px solid var(--border);
  text-align: left;
}
.plan-row:last-child {
  border-bottom: 0;
}
.plan-check {
  display: grid;
  width: 26px;
  height: 26px;
  flex: none;
  place-items: center;
  border-radius: 8px;
  background: var(--bg-subtle);
  color: var(--text-muted);
}
.plan-row:hover .plan-check {
  background: var(--accent-soft);
  color: var(--accent);
}
.plan-title {
  display: block;
  color: var(--text);
  font-size: 12.5px;
  font-weight: 600;
}
.plan-meta {
  display: block;
  margin-top: 1px;
  color: var(--text-faint);
  font-size: 10.5px;
}
.plan-empty,
.plan-alert,
.evening-note {
  padding-top: 12px;
  color: var(--text-muted);
  font-size: 11.5px;
  line-height: 1.55;
}
.plan-alert {
  color: var(--tag-red-text);
}
.evening-note {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 3px;
  border-top: 1px solid var(--border);
}
.evening-note strong {
  color: var(--text-strong);
}
.inline-link {
  margin-left: 6px;
  color: var(--accent);
  font-weight: 600;
  text-decoration: underline;
}
@media (max-width: 640px) {
  .today-work-page {
    padding: 20px 14px 88px;
  }
}
</style>
