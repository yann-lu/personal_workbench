<script setup lang="ts">
import { computed, type Component } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  BriefcaseBusiness,
  GraduationCap,
  House,
  Library,
  Moon,
  PanelLeftClose,
  PanelLeftOpen,
  Sun,
  Wrench,
} from 'lucide-vue-next'
import { useThemeStore } from '@/stores/theme'
import { useUiStore } from '@/stores/ui'

defineEmits<{ toggle: [] }>()
const props = defineProps<{ collapsed: boolean; mobile: boolean }>()

const route = useRoute()
const router = useRouter()
const themeStore = useThemeStore()
const uiStore = useUiStore()

interface NavItem {
  key: 'today' | 'work' | 'knowledge' | 'learning' | 'toolbox'
  label: string
  shortLabel: string
  icon: Component
  path: string
  active: boolean
}

const navItems = computed<NavItem[]>(() => {
  const path = route.path
  return [
    {
      key: 'today',
      label: '今天',
      shortLabel: '今天',
      icon: House,
      path: '/',
      active: path === '/' || path === '/today',
    },
    {
      key: 'work',
      label: '工作',
      shortLabel: '工作',
      icon: BriefcaseBusiness,
      path: '/work',
      active:
        path === '/work' ||
        path.startsWith('/p/') ||
        path.startsWith('/requirements') ||
        path.startsWith('/issues') ||
        path.startsWith('/assistant'),
    },
    {
      key: 'knowledge',
      label: '知识库',
      shortLabel: '知识库',
      icon: Library,
      path: '/knowledge',
      active:
        path.startsWith('/knowledge') ||
        path.startsWith('/local-library') ||
        path.startsWith('/search'),
    },
    {
      key: 'learning',
      label: '学习',
      shortLabel: '学习',
      icon: GraduationCap,
      path: '/learning',
      active: path.startsWith('/learning'),
    },
    {
      key: 'toolbox',
      label: 'AI 工具箱',
      shortLabel: '工具箱',
      icon: Wrench,
      path: '/toolbox',
      active: path.startsWith('/toolbox') || path.startsWith('/capabilities'),
    },
  ]
})

function go(item: NavItem): void {
  if (route.path !== item.path) void router.push(item.path)
}

function goHome(): void {
  if (route.path !== '/') void router.push('/')
}
</script>

<template>
  <aside
    v-if="!mobile"
    class="v2-rail flex shrink-0 flex-col border-r border-[var(--border)]"
    :style="{ width: collapsed ? '68px' : '228px' }"
  >
    <button
      class="v2-brand"
      :class="collapsed ? 'justify-center px-0' : ''"
      title="个人工作台"
      aria-label="返回今天"
      @click="goHome"
    >
      <span class="v2-brand-mark" aria-hidden="true">
        <svg viewBox="0 0 32 32" fill="none">
          <path d="M8 22.5c3.2-6.4 7.8-10.4 15.4-12.1" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" />
          <path d="M9.2 24c1.8-4.4 4.8-7.5 9.6-9.5" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" opacity=".62" />
          <path d="M20.6 8.2v6.8M17.2 11.6h6.8" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" />
        </svg>
      </span>
      <span v-if="!collapsed" class="v2-brand-copy">
        <span class="v2-brand-name">个人工作台</span>
        <span class="v2-brand-latin">PERSONAL WORKBENCH</span>
      </span>
    </button>

    <div v-if="!collapsed" class="v2-nav-label">导航</div>
    <nav class="v2-nav" aria-label="主导航">
      <button
        v-for="item in navItems"
        :key="item.key"
        class="v2-nav-item"
        :class="{ active: item.active, compact: collapsed }"
        :title="item.label"
        :aria-current="item.active ? 'page' : undefined"
        @click="go(item)"
      >
        <component :is="item.icon" :size="18" :stroke-width="1.7" />
        <span v-if="!collapsed">{{ item.label }}</span>
      </button>
    </nav>

    <div class="flex-1" />

    <div v-if="!collapsed" class="v2-rail-note">
      <span class="v2-rail-dot" />
      <div>
        <strong>本地优先</strong>
        <span>本地笔记仅在授权目录读取</span>
      </div>
    </div>
    <div class="v2-rail-foot" :class="collapsed ? 'flex-col items-center' : 'items-center justify-between'">
      <button
        class="v2-icon-button"
        :title="themeStore.mode === 'light' ? '切换深色' : '切换浅色'"
        :aria-label="themeStore.mode === 'light' ? '切换深色' : '切换浅色'"
        @click="themeStore.toggle()"
      >
        <Moon v-if="themeStore.mode === 'light'" :size="16" />
        <Sun v-else :size="16" />
      </button>
      <button
        class="v2-icon-button"
        :title="collapsed ? '展开侧栏' : '收起侧栏'"
        :aria-label="collapsed ? '展开侧栏' : '收起侧栏'"
        @click="$emit('toggle')"
      >
        <PanelLeftClose v-if="!collapsed" :size="16" />
        <PanelLeftOpen v-else :size="16" />
      </button>
    </div>
  </aside>

  <nav v-else class="v2-mobile-nav" aria-label="主导航">
    <button
      v-for="item in navItems"
      :key="item.key"
      class="v2-mobile-item"
      :class="{ active: item.active }"
      :aria-current="item.active ? 'page' : undefined"
      @click="go(item)"
    >
      <component :is="item.icon" :size="18" :stroke-width="1.7" />
      <span>{{ item.shortLabel }}</span>
    </button>
  </nav>
</template>

<style scoped>
.v2-rail {
  background: var(--bg-sidebar);
  min-height: 0;
  transition: width 200ms cubic-bezier(0.22, 1, 0.36, 1);
}
.v2-brand {
  display: flex;
  align-items: center;
  gap: 11px;
  min-height: 66px;
  padding: 18px 16px 12px;
  text-align: left;
  border-radius: 10px;
}
.v2-brand:hover .v2-brand-name {
  color: var(--accent);
}
.v2-brand-mark {
  display: grid;
  place-items: center;
  width: 32px;
  height: 32px;
  flex: 0 0 32px;
  border-radius: 9px;
  background: var(--accent);
  color: var(--accent-contrast);
}
.v2-brand-mark svg {
  width: 27px;
  height: 27px;
}
.v2-brand-copy {
  display: flex;
  min-width: 0;
  flex-direction: column;
  gap: 1px;
}
.v2-brand-name {
  color: var(--text-strong);
  font-size: 14px;
  font-weight: 700;
  letter-spacing: 0.01em;
  transition: color 140ms ease;
}
.v2-brand-latin {
  color: var(--text-faint);
  font-size: 9px;
  font-weight: 600;
  letter-spacing: 0.1em;
  white-space: nowrap;
}
.v2-nav-label {
  padding: 8px 26px 8px;
  color: var(--text-faint);
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 0.12em;
}
.v2-nav {
  display: grid;
  gap: 3px;
  padding: 0 12px;
}
.v2-nav-item {
  position: relative;
  display: flex;
  align-items: center;
  gap: 12px;
  height: 42px;
  width: 100%;
  padding: 0 12px;
  border-radius: 10px;
  color: var(--text);
  font-size: 14px;
  text-align: left;
  transition: background-color 140ms ease, color 140ms ease;
}
.v2-nav-item.compact {
  justify-content: center;
  padding: 0;
}
.v2-nav-item:hover {
  background: var(--bg-hover);
  color: var(--text-strong);
}
.v2-nav-item.active {
  background: var(--bg-selected);
  color: var(--accent);
  font-weight: 650;
}
.v2-nav-item.active::before {
  content: '';
  position: absolute;
  left: 3px;
  top: 12px;
  width: 3px;
  height: 18px;
  border-radius: 3px;
  background: var(--accent);
}
.v2-nav-item svg {
  flex: none;
  opacity: 0.86;
}
.v2-nav-item.active svg {
  opacity: 1;
}
.v2-rail-note {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin: 0 20px 12px;
  padding: 13px 0;
  border-top: 1px solid var(--border);
  color: var(--text-faint);
  font-size: 11px;
  line-height: 1.45;
}
.v2-rail-note strong {
  display: block;
  color: var(--text-muted);
  font-size: 11.5px;
  font-weight: 650;
}
.v2-rail-dot {
  width: 6px;
  height: 6px;
  flex: none;
  margin-top: 5px;
  border-radius: 999px;
  background: var(--accent);
}
.v2-rail-foot {
  display: flex;
  gap: 4px;
  padding: 12px 16px 16px;
  border-top: 1px solid var(--border);
}
.v2-icon-button {
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  border-radius: 9px;
  color: var(--text-muted);
  transition: background-color 140ms ease, color 140ms ease;
}
.v2-icon-button:hover {
  background: var(--bg-hover);
  color: var(--text-strong);
}
.v2-mobile-nav {
  position: fixed;
  z-index: 40;
  right: 0;
  bottom: 0;
  left: 0;
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  padding: 4px 4px calc(4px + env(safe-area-inset-bottom));
  border-top: 1px solid var(--border);
  background: color-mix(in srgb, var(--bg-surface) 96%, transparent);
}
.v2-mobile-item {
  display: flex;
  min-width: 0;
  height: 50px;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 3px;
  border-radius: 9px;
  color: var(--text-muted);
  font-size: 10.5px;
  line-height: 1.2;
  white-space: nowrap;
}
.v2-mobile-item.active {
  background: var(--bg-selected);
  color: var(--accent);
  font-weight: 650;
}
</style>
