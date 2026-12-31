<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { BriefcaseBusiness, Bug, CalendarDays, ClipboardList, Sparkles } from 'lucide-vue-next'

const route = useRoute()
const router = useRouter()

interface WorkTab {
  key: string
  label: string
  path: string
  icon: typeof BriefcaseBusiness
  active: boolean
}

const tabs = computed<WorkTab[]>(() => {
  const path = route.path
  return [
    {
      key: 'projects',
      label: '项目',
      path: '/work',
      icon: BriefcaseBusiness,
      active: path === '/work' || path.startsWith('/p/'),
    },
    {
      key: 'requirements',
      label: '需求',
      path: '/requirements',
      icon: ClipboardList,
      active: path.startsWith('/requirements'),
    },
    {
      key: 'issues',
      label: '问题',
      path: '/issues',
      icon: Bug,
      active: path.startsWith('/issues'),
    },
    {
      key: 'today',
      label: '今日任务',
      path: '/today',
      icon: CalendarDays,
      active: path === '/today',
    },
    {
      key: 'assistant',
      label: '排查助手',
      path: '/assistant',
      icon: Sparkles,
      active: path.startsWith('/assistant') || /^\/issues\/[^/]+\/trace\/?$/.test(path),
    },
  ]
})

function go(tab: WorkTab): void {
  if (route.path !== tab.path) void router.push(tab.path)
}
</script>

<template>
  <nav class="work-subnav" aria-label="工作模块">
    <button
      v-for="tab in tabs"
      :key="tab.key"
      type="button"
      class="work-subnav-item"
      :class="{ active: tab.active }"
      :aria-current="tab.active ? 'page' : undefined"
      @click="go(tab)"
    >
      <component :is="tab.icon" :size="14" />
      {{ tab.label }}
    </button>
  </nav>
</template>

<style scoped>
.work-subnav {
  display: flex;
  flex: none;
  align-items: center;
  gap: 4px;
  padding: 7px clamp(14px, 2.5vw, 34px);
  overflow-x: auto;
  border-bottom: 1px solid var(--border);
  background: var(--bg-app);
  scrollbar-width: none;
}
.work-subnav::-webkit-scrollbar {
  display: none;
}
.work-subnav-item {
  display: inline-flex;
  flex: none;
  align-items: center;
  gap: 6px;
  height: 31px;
  padding: 0 11px;
  border: 1px solid transparent;
  border-radius: 8px;
  color: var(--text-muted);
  font-size: 12px;
  font-weight: 550;
  white-space: nowrap;
  transition: background-color 120ms ease, color 120ms ease, border-color 120ms ease;
}
.work-subnav-item:hover {
  background: var(--bg-subtle);
  color: var(--text-strong);
}
.work-subnav-item.active {
  border-color: var(--border);
  background: var(--bg-surface);
  color: var(--text-strong);
  font-weight: 650;
  box-shadow: var(--shadow-soft);
}
@media (max-width: 640px) {
  .work-subnav {
    padding: 6px 10px;
  }
  .work-subnav-item {
    height: 30px;
    padding: 0 9px;
    font-size: 11.5px;
  }
}
@media (max-width: 430px) {
  .work-subnav {
    gap: 2px;
    padding: 6px 8px;
  }
  .work-subnav-item {
    gap: 0;
    padding: 0 7px;
    font-size: 11px;
  }
  .work-subnav-item svg {
    display: none;
  }
}
</style>
