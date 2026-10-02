import { computed, type Ref, ref, watch } from 'vue'
import { useElementSize, useScroll } from '@vueuse/core'

export interface VItem {
  height: number
}

export function useVariableVirtual(
  containerRef: Ref<HTMLElement | null>,
  items: Ref<VItem[]>,
  overscan = 8,
) {
  const scrollTop = ref(0)
  const { height: viewportHeight } = useElementSize(containerRef)
  const { y } = useScroll(containerRef)
  watch(y, (v) => (scrollTop.value = v))

  const offsets = computed(() => {
    const arr = new Float64Array(items.value.length + 1)
    let acc = 0
    for (let i = 0; i < items.value.length; i++) {
      arr[i] = acc
      acc += items.value[i].height
    }
    arr[items.value.length] = acc
    return arr
  })
  const totalHeight = computed(() => offsets.value[items.value.length] ?? 0)

  const startIndex = computed(() => {
    const target = scrollTop.value
    const arr = offsets.value
    let lo = 0
    let hi = items.value.length - 1
    while (lo < hi) {
      const mid = (lo + hi) >> 1
      if (arr[mid + 1] >= target) hi = mid
      else lo = mid + 1
    }
    return Math.max(0, lo - overscan)
  })

  const endIndex = computed(() => {
    const target = scrollTop.value + viewportHeight.value
    const arr = offsets.value
    let lo = 0
    let hi = items.value.length
    while (lo < hi) {
      const mid = (lo + hi) >> 1
      if (arr[mid] >= target) hi = mid
      else lo = mid + 1
    }
    return Math.min(items.value.length, lo + overscan)
  })

  const offsetY = computed(() => offsets.value[startIndex.value] ?? 0)

  function indexAt(yPos: number): number {
    const arr = offsets.value
    let lo = 0
    let hi = items.value.length - 1
    while (lo < hi) {
      const mid = (lo + hi) >> 1
      if (arr[mid + 1] > yPos) hi = mid
      else lo = mid + 1
    }
    return lo
  }

  return { startIndex, endIndex, totalHeight, offsetY, indexAt, offsets, viewportHeight, scrollTop }
}
