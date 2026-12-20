<script setup lang="ts">
import { computed, ref, onMounted } from 'vue'
import TopBar from './TopBar.vue'
import Sidebar from './Sidebar.vue'
import { useProjectStore } from '@/entities/project/store'
import { useSessionStore } from '@/stores/session'
import { useMediaQuery } from '@vueuse/core'
import { useUiStore } from '@/stores/ui'

const projectStore = useProjectStore()
const sessionStore = useSessionStore()
const uiStore = useUiStore()

const isTablet = useMediaQuery('(min-width: 768px)')
const compact = useMediaQuery('(max-width: 1023px)')
const collapsed = computed(() => compact.value ? compactCollapsed.value : uiStore.sidebarCollapsed)
const compactCollapsed = ref(true)

function toggleSidebar() {
  if (compact.value) compactCollapsed.value = !compactCollapsed.value
  else uiStore.toggleSidebar()
}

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
  <div class="flex h-full bg-[var(--bg-app)]">
    <Sidebar :collapsed="collapsed" :mobile="!isTablet" @toggle="toggleSidebar" />
    <div class="flex min-w-0 flex-1 flex-col">
      <TopBar />
      <main class="relative min-h-0 min-w-0 flex-1 max-md:pb-16">
        <RouterView v-slot="{ Component, route }">
          <Transition name="view">
            <component :is="Component" :key="route.matched[1]?.path" />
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
