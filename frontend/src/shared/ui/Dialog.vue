<script setup lang="ts">
import { onBeforeUnmount, watch } from 'vue'
import { X } from 'lucide-vue-next'

const props = withDefaults(
  defineProps<{ open: boolean; title?: string; width?: number }>(),
  { width: 440 },
)
const emit = defineEmits<{ close: [] }>()

function onKey(e: KeyboardEvent) {
  if (e.key === 'Escape' && props.open) emit('close')
}
watch(
  () => props.open,
  (open) => {
    if (open) document.addEventListener('keydown', onKey)
    else document.removeEventListener('keydown', onKey)
  },
)
onBeforeUnmount(() => document.removeEventListener('keydown', onKey))
</script>

<template>
  <Teleport to="body">
    <Transition name="fade">
      <div
        v-if="open"
        class="fixed inset-0 z-[150] flex items-center justify-center p-4"
        @pointerdown.self="emit('close')"
      >
        <div class="pointer-events-none absolute inset-0 bg-slate-950/45" />
        <div
          role="dialog" aria-modal="true" :aria-label="title"
          class="relative max-h-[92dvh] overflow-y-auto w-full rounded-[16px] border border-[var(--border)] bg-[var(--bg-surface)] shadow-[var(--shadow-pop)] anim-pop"
          :style="{ maxWidth: `${width}px` }"
        >
          <div
            v-if="title || $slots.header"
            class="flex items-center justify-between px-6 pt-5 pb-2"
          >
            <h3 class="text-[16px] font-bold">{{ title }}</h3>
            <slot name="header" />
            <button
              class="text-[var(--text-muted)] hover:text-[var(--text)] p-1.5 rounded-full hover:bg-[var(--bg-hover)] -mr-1.5"
              aria-label="关闭"
              @click="emit('close')"
            >
              <X :size="17" />
            </button>
          </div>
          <div class="px-6 py-3">
            <slot />
          </div>
          <div v-if="$slots.footer" class="flex justify-end gap-2 border-t border-line bg-app px-6 py-4">
            <slot name="footer" />
          </div>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.fade-enter-active,
.fade-leave-active {
  transition: opacity var(--dur-pop) var(--ease-out);
}
.fade-enter-from,
.fade-leave-to {
  opacity: 0;
}
</style>
