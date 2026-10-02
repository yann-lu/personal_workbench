import { computed, type Ref, ref, watch } from 'vue'
import { useElementSize, useScroll } from '@vueuse/core'

export interface VirtualOptions {
  overscan?: number
}

export function useVirtualScroll(
  containerRef: Ref<HTMLElement | null>,
  itemCount: Ref<number>,
  itemHeight: Ref<number>,
  options: VirtualOptions = {},
) {
  const overscan = options.overscan ?? 8
  const scrollTop = ref(0)
  const { height: viewportHeight } = useElementSize(containerRef)

  const { x, y } = useScroll(containerRef)
  watch([x, y], () => {
    scrollTop.value = y.value
  })

  const startIndex = computed(() =>
    Math.max(0, Math.floor(scrollTop.value / itemHeight.value) - overscan),
  )
  const visibleCount = computed(() =>
    Math.ceil(viewportHeight.value / itemHeight.value) + overscan * 2,
  )
  const endIndex = computed(() =>
    Math.min(itemCount.value, startIndex.value + visibleCount.value),
  )
  const totalHeight = computed(() => itemCount.value * itemHeight.value)
  const offsetY = computed(() => startIndex.value * itemHeight.value)

  function scrollToIndex(index: number) {
    const el = containerRef.value
    if (!el) return
    el.scrollTo({ top: index * itemHeight.value })
  }

  return { startIndex, endIndex, totalHeight, offsetY, viewportHeight, scrollTop, scrollToIndex }
}
