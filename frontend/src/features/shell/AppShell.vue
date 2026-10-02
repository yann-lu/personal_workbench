<script setup lang="ts">
import { onMounted } from 'vue'
import TopBar from './TopBar.vue'
import Sidebar from './Sidebar.vue'
import { useProjectStore } from '@/entities/project/store'
import { useSessionStore } from '@/stores/session'
import { useMediaQuery } from '@vueuse/core'
import { computed } from 'vue'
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
      <main class="relative min-w-0 flex-1">
        <RouterView v-slot="{ Component }">
          <Transition name="view" mode="out-in">
            <component :is="Component" />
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
}
.view-leave-to {
  opacity: 0;
}
</style>
