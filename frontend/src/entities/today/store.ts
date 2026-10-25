import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { fetchToday } from './api'
import type { TodayData } from './types'

/**
 * 今日视图 store：侧栏徽章与今日页共享同一份数据。
 * count = 逾期未完成 + 今日到期未完成，GET /api/today 两组长度之和。
 */
export const useTodayStore = defineStore('today', () => {
  const overdue = ref<TodayData['overdue']>([])
  const today = ref<TodayData['today']>([])
  const loaded = ref(false)

  const count = computed(() => overdue.value.length + today.value.length)

  async function fetch(force = false): Promise<TodayData> {
    if (loaded.value && !force) {
      return { overdue: overdue.value, today: today.value }
    }
    const data = await fetchToday()
    overdue.value = data.overdue
    today.value = data.today
    loaded.value = true
    return data
  }

  /** 用已知数据回填（今日页自身拉取后同步徽章，避免重复请求） */
  function setData(data: TodayData): void {
    overdue.value = data.overdue
    today.value = data.today
    loaded.value = true
  }

  return { overdue, today, loaded, count, fetch, setData }
})
