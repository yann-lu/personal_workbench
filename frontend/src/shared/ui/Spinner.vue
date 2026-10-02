<script setup lang="ts">
import { Loader2 } from 'lucide-vue-next'
withDefaults(defineProps<{ size?: number }>(), { size: 16 })
</script>

<template>
  <Loader2 :size="size" class="animate-spin text-[var(--text-muted)]" />
</template>
