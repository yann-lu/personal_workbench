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
  const standaloneOverdue = ref<TodayData['standaloneOverdue']>([])
  const standaloneToday = ref<TodayData['standaloneToday']>([])
  const standaloneUpcoming = ref<TodayData['standaloneUpcoming']>([])
  const standaloneCompleted = ref<TodayData['standaloneCompleted']>([])
  const completedProject = ref<TodayData['completedProject']>([])
  const loaded = ref(false)

  const count = computed(
    () =>
      overdue.value.length +
      today.value.length +
      standaloneOverdue.value.length +
      standaloneToday.value.length,
  )

  function apply(data: TodayData): void {
    overdue.value = data.overdue
    today.value = data.today
    standaloneOverdue.value = data.standaloneOverdue
    standaloneToday.value = data.standaloneToday
    standaloneUpcoming.value = data.standaloneUpcoming
    standaloneCompleted.value = data.standaloneCompleted
    completedProject.value = data.completedProject
    loaded.value = true
  }

  async function fetch(force = false): Promise<TodayData> {
    if (loaded.value && !force) {
      return {
        overdue: overdue.value,
        today: today.value,
        standaloneOverdue: standaloneOverdue.value,
        standaloneToday: standaloneToday.value,
        standaloneUpcoming: standaloneUpcoming.value,
        standaloneCompleted: standaloneCompleted.value,
        completedProject: completedProject.value,
      }
    }
    const data = await fetchToday()
    apply(data)
    return data
  }

  /** 用已知数据回填（今日页自身拉取后同步徽章，避免重复请求） */
  function setData(data: TodayData): void {
    apply(data)
  }

  async function refresh(): Promise<TodayData> {
    const data = await fetchToday()
    apply(data)
    return data
  }

  return {
    overdue,
    today,
    standaloneOverdue,
    standaloneToday,
    standaloneUpcoming,
    standaloneCompleted,
    completedProject,
    loaded,
    count,
    fetch,
    refresh,
    setData,
  }
})
