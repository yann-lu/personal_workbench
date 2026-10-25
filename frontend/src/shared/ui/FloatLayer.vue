<script lang="ts">
// 嵌套浮层（Popover 里再开 Dropdown 等）的面板都 Teleport 到 body，DOM 上不在
// 父面板内；外层的文档级 pointerdown 若只认自己的面板，会把点在子面板上的操作
// 误判为「点在外面」而整层误关。打开中的面板统一登记在此，落点在任何面板内
// 都视为浮层内部点击。
const openFloatPanels = new Set<HTMLElement>()
</script>

<script setup lang="ts">
import { nextTick, onBeforeUnmount, ref, watch } from 'vue'

type Placement = 'bottom-start' | 'bottom-end' | 'bottom' | 'top-start' | 'top-end' | 'top' | 'right-start'

const props = withDefaults(
  defineProps<{
    open: boolean
    placement?: Placement
    width?: number | string
    offset?: number
  }>(),
  { placement: 'bottom-start', offset: 6 },
)
const emit = defineEmits<{ close: [] }>()

const triggerRef = ref<HTMLElement | null>(null)
const panelRef = ref<HTMLElement | null>(null)
const style = ref<Record<string, string>>({})

function position() {
  const trigger = triggerRef.value
  const panel = panelRef.value
  if (!trigger || !panel) return
  const rect = trigger.getBoundingClientRect()
  const prect = panel.getBoundingClientRect()
  const w = typeof props.width === 'number' ? `${props.width}px` : props.width ?? 'auto'
  let top = rect.bottom + props.offset
  let left = rect.left
  if (props.placement.startsWith('top')) {
    top = rect.top - prect.height - props.offset
  }
  switch (props.placement) {
    case 'bottom-end':
    case 'top-end':
      left = rect.right - prect.width
      break
    case 'bottom':
      left = rect.left + rect.width / 2 - prect.width / 2
      break
    default:
      left = rect.left
  }
  if (props.placement === 'right-start') {
    top = rect.top
    left = rect.right + props.offset
  }
  left = Math.max(8, Math.min(left, window.innerWidth - prect.width - 8))
  top = Math.max(8, Math.min(top, window.innerHeight - prect.height - 8))
  style.value = {
    top: `${top}px`,
    left: `${left}px`,
    width: w,
  }
}

function onDocPointer(e: PointerEvent) {
  const target = e.target as Node
  for (const panel of openFloatPanels) {
    if (panel.contains(target)) return
  }
  if (triggerRef.value?.contains(target)) return
  emit('close')
}
function onKey(e: KeyboardEvent) {
  if (e.key === 'Escape') {
    e.stopPropagation()
    emit('close')
  }
}
function onResize() {
  if (props.open) position()
}

watch(
  () => props.open,
  async (open) => {
    if (open) {
      await nextTick()
      position()
      if (panelRef.value) openFloatPanels.add(panelRef.value)
      document.addEventListener('pointerdown', onDocPointer, true)
      document.addEventListener('keydown', onKey, true)
      window.addEventListener('resize', onResize)
    } else {
      if (panelRef.value) openFloatPanels.delete(panelRef.value)
      document.removeEventListener('pointerdown', onDocPointer, true)
      document.removeEventListener('keydown', onKey, true)
      window.removeEventListener('resize', onResize)
    }
  },
)

onBeforeUnmount(() => {
  if (panelRef.value) openFloatPanels.delete(panelRef.value)
  document.removeEventListener('pointerdown', onDocPointer, true)
  document.removeEventListener('keydown', onKey, true)
  window.removeEventListener('resize', onResize)
})
</script>

<template>
  <span ref="triggerRef" class="inline-flex">
    <slot name="trigger" />
  </span>
  <Teleport to="body">
    <div
      v-if="open"
      ref="panelRef"
      class="fixed z-[90] anim-pop"
      :style="style"
    >
      <slot />
    </div>
  </Teleport>
</template>
