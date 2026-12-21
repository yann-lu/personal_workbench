<script setup lang="ts">
import { CheckCircle2, Info, XCircle } from 'lucide-vue-next'
import { useToastStore } from './toast-store'

const toastStore = useToastStore()

const icons = {
  info: Info,
  success: CheckCircle2,
  error: XCircle,
}
const colors = {
  info: 'var(--info)',
  success: 'var(--success)',
  error: 'var(--danger)',
}
</script>

<template>
  <Teleport to="body">
    <div aria-live="polite" class="fixed max-md:bottom-20 bottom-5 right-5 z-[200] flex flex-col gap-2 items-end">
      <TransitionGroup name="toast">
        <div
          v-for="toast in toastStore.toasts"
          :key="toast.id"
          class="flex items-center gap-2.5 rounded-[12px] border border-[var(--border)] bg-[var(--bg-surface)] py-2.5 pl-3.5 pr-2 shadow-[var(--shadow-pop)] min-w-[240px] max-w-[min(380px,90vw)]"
          style="animation: toast-in var(--dur-pop) var(--ease-out) both"
        >
          <component
            :is="icons[toast.kind]"
            :size="17"
            :style="{ color: colors[toast.kind] }"
          />
          <span class="text-[13px] text-[var(--text)] flex-1 break-all">{{ toast.message }}</span>
          <button
            v-if="toast.actionLabel && toast.action"
            class="text-[12.5px] font-medium text-[var(--accent)] hover:underline px-1"
            @click="toast.action?.(); toastStore.dismiss(toast.id)"
          >
            {{ toast.actionLabel }}
          </button>
          <button
            aria-label="关闭提示" class="text-[var(--text-faint)] hover:text-[var(--text-muted)] px-1"
            @click="toastStore.dismiss(toast.id)"
          >
            ×
          </button>
        </div>
      </TransitionGroup>
    </div>
  </Teleport>
</template>

<style scoped>
.toast-leave-active {
  transition: all var(--dur-pop) var(--ease-out);
}
.toast-leave-to {
  opacity: 0;
  transform: translateX(16px);
}
</style>
