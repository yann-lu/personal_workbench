<script setup lang="ts">
import { computed, ref, onMounted, watch } from 'vue'
import TopBar from './TopBar.vue'
import Sidebar from './Sidebar.vue'
import WorkSubnav from './WorkSubnav.vue'
import StewardDrawer from '@/features/steward/StewardDrawer.vue'
import { useProjectStore } from '@/entities/project/store'
import { useSessionStore } from '@/stores/session'
import { useStewardStore } from '@/stores/steward'
import { useMediaQuery } from '@vueuse/core'
import { useUiStore } from '@/stores/ui'
import { useRoute } from 'vue-router'

const projectStore = useProjectStore()
const sessionStore = useSessionStore()
const stewardStore = useStewardStore()
const uiStore = useUiStore()
const route = useRoute()

const isTablet = useMediaQuery('(min-width: 768px)')
const compact = useMediaQuery('(max-width: 1023px)')
const collapsed = computed(() => compact.value ? compactCollapsed.value : uiStore.sidebarCollapsed)
const compactCollapsed = ref(true)
const isWorkSection = computed(() => {
  const path = route.path
  return path === '/work'
    || path.startsWith('/p/')
    || path.startsWith('/requirements')
    || path.startsWith('/issues')
    || path.startsWith('/assistant')
    || path === '/today'
})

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
  await stewardStore.syncRoute(route)
})

watch(
  () => route.fullPath,
  () => {
    void stewardStore.syncRoute(route)
  },
)
</script>

<template>
  <div class="flex h-full bg-[var(--bg-app)]">
    <Sidebar :collapsed="collapsed" :mobile="!isTablet" @toggle="toggleSidebar" />
    <div class="flex min-w-0 flex-1 flex-col">
      <TopBar />
      <main class="flex min-h-0 min-w-0 flex-1 flex-col max-md:pb-16">
        <WorkSubnav v-if="isWorkSection" />
        <div class="relative min-h-0 min-w-0 flex-1">
          <RouterView v-slot="{ Component, route }">
            <component :is="Component" :key="route.matched[1]?.path" />
          </RouterView>
        </div>
      </main>
    </div>
    <StewardDrawer />
  </div>
</template>
