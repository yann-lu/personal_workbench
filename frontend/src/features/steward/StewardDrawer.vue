<script setup lang="ts">
import { nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { useStewardStore } from '@/stores/steward'
import StewardConversation from './StewardConversation.vue'

const store = useStewardStore()
const panelRef = ref<HTMLElement | null>(null)

function onKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape' && store.drawerOpen) {
    store.closeDrawer()
  }
}

watch(
  () => store.drawerOpen,
  (open) => {
    if (open) {
      document.addEventListener('keydown', onKeydown)
      void nextTick(() => panelRef.value?.focus())
    } else {
      document.removeEventListener('keydown', onKeydown)
    }
  },
  { immediate: true },
)

onBeforeUnmount(() => document.removeEventListener('keydown', onKeydown))
</script>

<template>
  <Teleport to="body">
    <div v-if="store.drawerOpen" class="st-drawer-layer">
      <button
        type="button"
        class="st-drawer-backdrop"
        aria-label="关闭工作台助手"
        @click="store.closeDrawer()"
      />
      <aside
        ref="panelRef"
        class="st-drawer-panel"
        role="dialog"
        aria-modal="true"
        aria-label="工作台助手"
        tabindex="-1"
      >
        <StewardConversation context="drawer" />
      </aside>
    </div>
  </Teleport>
</template>

<style scoped>
.st-drawer-layer {
  position: fixed;
  inset: 0;
  z-index: 100;
  display: flex;
  justify-content: flex-end;
}
.st-drawer-backdrop {
  position: absolute;
  inset: 0;
  background: rgba(18, 25, 22, 0.28);
}
.st-drawer-panel {
  position: relative;
  width: min(460px, 100vw);
  height: 100%;
  outline: none;
  border-left: 1px solid var(--border);
  background: var(--bg-surface);
  box-shadow: -18px 0 48px rgba(17, 28, 23, 0.18);
  animation: drawer-in 160ms ease-out;
}
@keyframes drawer-in {
  from {
    opacity: 0.5;
    transform: translateX(18px);
  }
  to {
    opacity: 1;
    transform: translateX(0);
  }
}
@media (max-width: 640px) {
  .st-drawer-panel {
    width: 100vw;
    border-left: 0;
    box-shadow: none;
  }
  .st-drawer-backdrop {
    display: none;
  }
}
</style>
