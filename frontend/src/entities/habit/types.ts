/** 习惯模块：习惯定义 + 每日 done/skip 打卡（可回溯） */

import type { TagColor } from '@/shared/types'

export type HabitStatus = 'done' | 'skip'

/** 逐日记录：无记录时 status 为 null */
export interface HabitDay {
  date: string
  status: HabitStatus | null
  intensity: number | null
}

/** GET /api/habits 返回的习惯（含打卡统计与近 84 天记录） */
export interface Habit {
  id: string
  name: string
  color: TagColor
  /** 今天是否已完成（done） */
  checkedToday: boolean
  /** 当前连击（skip 不断连击；今天无记录则从昨天起数） */
  streak: number
  /** 本月完成次数（不含 skip） */
  monthCount: number
  /** 近 84 天（12 周）逐日记录，date 升序，最后一天为今天 */
  heatmap: HabitDay[]
}

export interface CreateHabitRequest {
  name: string
  color: TagColor
}

/** 打卡后某日最新状态，取消后 status 为 null */
export interface HabitCheckinResult {
  date: string
  status: HabitStatus | null
  intensity: number | null
}

export interface CheckinHabitRequest {
  date: string
  status: HabitStatus
  intensity?: number | null
}

/** 周几频率项：weekday 1=周一 … 7=周日 */
export interface HabitWeekday {
  weekday: number
  done: number
  skip: number
  elapsed: number
  rate: number
}

/** 月历单元格 */
export interface HabitMatrixCell {
  date: string
  inMonth: boolean
  status: HabitStatus | null
  intensity: number | null
}

/** GET /api/habits/{id}/stats 统计四件套 */
export interface HabitStats {
  streak: number
  bestStreak: number
  totalDone: number
  totalSkip: number
  intensityTrend: HabitDay[]
  weekdayFreq: HabitWeekday[]
  month: string
  monthMatrix: { days: HabitMatrixCell[] }[]
}
