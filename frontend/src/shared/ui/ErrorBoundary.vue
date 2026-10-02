<script setup lang="ts">
import { onErrorCaptured, ref } from 'vue'

const error = ref<Error | null>(null)

onErrorCaptured((err) => {
  error.value = err instanceof Error ? err : new Error(String(err))
  return false
})

function reset() {
  error.value = null
}
</script>

<template>
  <div v-if="error" class="flex h-full w-full items-center justify-center p-10">
    <div class="max-w-[420px] text-center">
      <h3 class="font-display text-[22px] mb-2">页面开小差了</h3>
      <p class="text-[13px] text-[var(--text-muted)] mb-4 break-words">
        {{ error.message }}
      </p>
      <button
        class="h-9 rounded-[10px] bg-[var(--accent)] px-4 text-[13px] text-[var(--accent-contrast)]"
        @click="reset"
      >
        重试
      </button>
    </div>
  </div>
  <slot v-else />
</template>
