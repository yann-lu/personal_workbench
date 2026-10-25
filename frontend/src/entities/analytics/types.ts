/** 复盘分析聚合（GET /api/journal/analytics） */

export type AnalyticsRange = 'week' | 'month' | 'quarter' | 'year'

export interface AnalyticsBestDay {
  date: string
  focusSeconds: number
}

export interface AnalyticsPrev {
  completedTasks: number
  focusSeconds: number
  pomodoroCount: number
  activeDays: number
}

export interface AnalyticsKpi {
  completedTasks: number
  focusSeconds: number
  pomodoroCount: number
  activeDays: number
  avgDailyFocusSeconds: number
  bestDay: AnalyticsBestDay | null
  prev: AnalyticsPrev
}

/** 区间逐日聚合（无数据补零） */
export interface AnalyticsDayPoint {
  date: string
  focusSeconds: number
  pomodoroCount: number
  completedCount: number
}

/** 年热力图单日 */
export interface AnalyticsYearDay {
  date: string
  completedTasks: number
  focusSeconds: number
}

/** 星期×小时矩阵单格：weekday 1=周一 … 7=周日 */
export interface AnalyticsCell {
  weekday: number
  hour: number
  value: number
}

export interface AnalyticsProject {
  projectId: string
  name: string
  color: string | null
  focusSeconds: number
  completedTasks: number
}

export interface AnalyticsHabit {
  id: string
  name: string
  color: string
  checkins: number
  rate: number
}

export interface AnalyticsHabits {
  totalHabits: number
  checkins: number
  rate: number
  items: AnalyticsHabit[]
}

export interface AnalyticsProblems {
  solved: number
  dueReview: number
}

export interface AnalyticsStage {
  stage: string
  count: number
}

export interface AnalyticsJobs {
  applied: number
  byStage: AnalyticsStage[]
}

export interface Analytics {
  range: AnalyticsRange
  start: string
  end: string
  kpi: AnalyticsKpi
  days: AnalyticsDayPoint[]
  yearDays: AnalyticsYearDay[]
  weekdayHour: AnalyticsCell[]
  projects: AnalyticsProject[]
  habits: AnalyticsHabits
  problems: AnalyticsProblems
  jobs: AnalyticsJobs
}
