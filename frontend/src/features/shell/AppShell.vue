<script setup lang="ts">
import { computed, onMounted } from 'vue'
import TopBar from './TopBar.vue'
import Sidebar from './Sidebar.vue'
import { useProjectStore } from '@/entities/project/store'
import { useSessionStore } from '@/stores/session'
import { useMediaQuery } from '@vueuse/core'
import { useUiStore } from '@/stores/ui'

const projectStore = useProjectStore()
const sessionStore = useSessionStore()
const uiStore = useUiStore()

const isDesktop = useMediaQuery('(min-width: 1280px)')
const isTablet = useMediaQuery('(min-width: 768px)')

const collapsed = computed(() => {
  if (!isDesktop.value && isTablet.value) return true
  return uiStore.sidebarCollapsed
})

onMounted(async () => {
  try {
    await sessionStore.fetchMe()
    await projectStore.load()
  } catch {
    // interceptor handles
  }
})
</script>

<template>
  <div class="flex h-full flex-col bg-[var(--bg-app)]">
    <TopBar />
    <div class="flex min-h-0 flex-1">
      <Sidebar :collapsed="collapsed" :mobile="!isTablet" />
      <main class="relative min-w-0 flex-1 bg-[var(--bg-surface)] max-md:pb-16">
        <!-- :key 按 depth-0 匹配记录取键：强制跨模块导航走完整的 out-in 替换，规避无 key 时
             连续导航后 Transition 状态失步导致页面空白（项目页内子路由共享同一 key，不重挂载） -->
        <RouterView v-slot="{ Component, route }">
          <Transition name="view">
            <component :is="Component" :key="route.matched[0]?.path" />
          </Transition>
        </RouterView>
      </main>
    </div>
  </div>
</template>

<style scoped>
.view-enter-active {
  transition:
    opacity var(--dur-view) var(--ease-view),
    transform var(--dur-view) var(--ease-view);
}
.view-enter-from {
  opacity: 0;
  transform: translateY(6px);
}
.view-leave-active {
  transition: opacity 140ms var(--ease-out);
  /* 离场页脱离文档流叠在原位淡出，避免交叉过渡时两页上下堆叠跳动 */
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
}
.view-leave-to {
  opacity: 0;
}
</style>
