<script setup lang="ts">
import { onMounted } from 'vue'
import { useThemeStore } from '@/stores/theme'
import Toaster from '@/shared/ui/Toaster.vue'
import CommandPalette from '@/features/command/CommandPalette.vue'
import ErrorBoundary from '@/shared/ui/ErrorBoundary.vue'

const themeStore = useThemeStore()
onMounted(() => {
  themeStore.init()
})
</script>

<template>
  <ErrorBoundary>
    <RouterView />
  </ErrorBoundary>
  <CommandPalette />
  <Toaster />
</template>
