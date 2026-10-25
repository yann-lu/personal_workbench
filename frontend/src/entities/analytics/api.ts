import { getData } from '@/shared/lib/http'
import type {
  Analytics,
  AnalyticsDayPoint,
  AnalyticsCell,
  AnalyticsHabit,
  AnalyticsHabits,
  AnalyticsJobs,
  AnalyticsKpi,
  AnalyticsProject,
  AnalyticsProblems,
  AnalyticsRange,
  AnalyticsYearDay,
} from './types'

interface RawDayPoint {
  date: string
  focusSeconds: number
  pomodoroCount: number
  completedCount: number
}

interface RawYearDay {
  date: string
  completedTasks: number
  focusSeconds: number
}

interface RawCell {
  weekday: number
  hour: number
  value: number
}

interface RawProject {
  projectId: number
  name: string
  color: string | null
  focusSeconds: number
  completedTasks: number
}

interface RawHabit {
  id: number
  name: string
  color: string
  checkins: number
  rate: number
}

interface RawHabits {
  totalHabits: number
  checkins: number
  rate: number
  items: RawHabit[]
}

interface RawProblems {
  solved: number
  dueReview: number
}

interface RawStage {
  stage: string
  count: number
}

interface RawJobs {
  applied: number
  byStage: RawStage[]
}

interface RawKpi {
  completedTasks: number
  focusSeconds: number
  pomodoroCount: number
  activeDays: number
  avgDailyFocusSeconds: number
  bestDay: { date: string; focusSeconds: number } | null
  prev: {
    completedTasks: number
    focusSeconds: number
    pomodoroCount: number
    activeDays: number
  }
}

interface RawAnalytics {
  range: AnalyticsRange
  start: string
  end: string
  kpi: RawKpi
  days: RawDayPoint[]
  yearDays: RawYearDay[]
  weekdayHour: RawCell[]
  projects: RawProject[]
  habits: RawHabits
  problems: RawProblems
  jobs: RawJobs
}

/** GET /api/journal/analytics?range=&anchor=：复盘分析聚合 */
export async function fetchAnalytics(
  range: AnalyticsRange,
  anchor?: string,
): Promise<Analytics> {
  const raw = await getData<RawAnalytics>('/api/journal/analytics', {
    range,
    ...(anchor ? { anchor } : {}),
  })
  const kpi: AnalyticsKpi = {
    completedTasks: raw.kpi.completedTasks ?? 0,
    focusSeconds: raw.kpi.focusSeconds ?? 0,
    pomodoroCount: raw.kpi.pomodoroCount ?? 0,
    activeDays: raw.kpi.activeDays ?? 0,
    avgDailyFocusSeconds: raw.kpi.avgDailyFocusSeconds ?? 0,
    bestDay: raw.kpi.bestDay,
    prev: {
      completedTasks: raw.kpi.prev?.completedTasks ?? 0,
      focusSeconds: raw.kpi.prev?.focusSeconds ?? 0,
      pomodoroCount: raw.kpi.prev?.pomodoroCount ?? 0,
      activeDays: raw.kpi.prev?.activeDays ?? 0,
    },
  }
  const days: AnalyticsDayPoint[] = (raw.days ?? []).map((d) => ({
    date: d.date,
    focusSeconds: d.focusSeconds ?? 0,
    pomodoroCount: d.pomodoroCount ?? 0,
    completedCount: d.completedCount ?? 0,
  }))
  const yearDays: AnalyticsYearDay[] = (raw.yearDays ?? []).map((d) => ({
    date: d.date,
    completedTasks: d.completedTasks ?? 0,
    focusSeconds: d.focusSeconds ?? 0,
  }))
  const weekdayHour: AnalyticsCell[] = (raw.weekdayHour ?? []).map((c) => ({
    weekday: c.weekday,
    hour: c.hour,
    value: c.value ?? 0,
  }))
  const projects: AnalyticsProject[] = (raw.projects ?? []).map((p) => ({
    projectId: String(p.projectId),
    name: p.name,
    color: p.color,
    focusSeconds: p.focusSeconds ?? 0,
    completedTasks: p.completedTasks ?? 0,
  }))
  const habits: AnalyticsHabits = {
    totalHabits: raw.habits?.totalHabits ?? 0,
    checkins: raw.habits?.checkins ?? 0,
    rate: raw.habits?.rate ?? 0,
    items: (raw.habits?.items ?? []).map(
      (h): AnalyticsHabit => ({
        id: String(h.id),
        name: h.name,
        color: h.color,
        checkins: h.checkins ?? 0,
        rate: h.rate ?? 0,
      }),
    ),
  }
  const problems: AnalyticsProblems = {
    solved: raw.problems?.solved ?? 0,
    dueReview: raw.problems?.dueReview ?? 0,
  }
  const jobs: AnalyticsJobs = {
    applied: raw.jobs?.applied ?? 0,
    byStage: (raw.jobs?.byStage ?? []).map((s) => ({
      stage: s.stage,
      count: s.count ?? 0,
    })),
  }
  return {
    range: raw.range,
    start: raw.start,
    end: raw.end,
    kpi,
    days,
    yearDays,
    weekdayHour,
    projects,
    habits,
    problems,
    jobs,
  }
}
