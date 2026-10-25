import type { ID } from '@/shared/types'

/** 模式：1=正计时 2=倒计时 3=手动补录 */
export type PomodoroMode = 1 | 2 | 3

/** 会话状态：1=进行中 2=完成 3=中断 */
export type PomodoroStatus = 1 | 2 | 3

export interface PomodoroSession {
  id: ID
  taskId: ID | null
  mode: PomodoroMode
  plannedSeconds: number | null
  elapsedSeconds: number
  status: PomodoroStatus
  startedAt: string
  pausedAt: string | null
  endedAt: string | null
}

export interface PomodoroSessionSummary {
  id: ID
  taskId: ID | null
  mode: PomodoroMode
  status: PomodoroStatus
  plannedSeconds: number | null
  elapsedSeconds: number
  startedAt: string
  endedAt: string | null
}

/** 专注明细分页筛选：全部可选；mode/status 传枚举值，from/to 为 yyyy-MM-dd（含边界） */
export interface PomodoroSessionPageFilter {
  mode?: PomodoroMode
  status?: PomodoroStatus
  from?: string
  to?: string
}

export interface PomodoroSettings {
  focusMinutes: number
  breakMinutes: number
  autoStartBreak: boolean
}

export interface PomodoroDailyStat {
  date: string
  seconds: number
  count: number
}

export interface PomodoroTaskStat {
  taskId: ID
  seconds: number
  count: number
}

/** 统计时间范围：today/week/month/last30/last90/all */
export type PomodoroStatsRange = 'today' | 'week' | 'month' | 'last30' | 'last90' | 'all'

export interface PomodoroHourStat {
  hour: number
  seconds: number
  count: number
}

export interface PomodoroWeekdayStat {
  /** 1=周一 … 7=周日 */
  weekday: number
  seconds: number
  count: number
}

export interface PomodoroProjectStat {
  projectId: ID
  seconds: number
  count: number
}

export interface PomodoroStats {
  range: PomodoroStatsRange
  /** 范围起始自然日 yyyy-MM-dd（含）；all 时为最早记录日期，无记录为 null */
  rangeStart: string | null
  /** 今日合计（与 range 无关，供页头常驻展示） */
  todaySeconds: number
  todayCount: number
  /** 所选范围内合计（只计完成会话） */
  totalSeconds: number
  totalCount: number
  /** 范围内有完成专注的自然日天数 */
  focusDays: number
  /** 范围内中断会话次数（不进时长分布） */
  interruptedCount: number
  avgSessionSeconds: number
  maxSessionSeconds: number
  /** 全历史连续专注天数（今天未专注时从昨天起算） */
  streakCurrent: number
  streakLongest: number
  /** 全历史合计（与 range 无关） */
  allTimeSeconds: number
  allTimeCount: number
  daily: PomodoroDailyStat[]
  hourDist: PomodoroHourStat[]
  weekdayDist: PomodoroWeekdayStat[]
  projectStats: PomodoroProjectStat[]
  taskTop: PomodoroTaskStat[]
}

export interface PomodoroStartRequest {
  taskId?: ID | null
  mode: PomodoroMode
  plannedSeconds?: number | null
}

export interface PomodoroManualCreateRequest {
  taskId?: ID | null
  /** 开始时间，yyyy-MM-ddTHH:mm */
  startedAt: string
  /** 专注时长（分钟），1-1440 */
  durationMinutes: number
}

export interface PomodoroActiveSnapshot {
  session: PomodoroSession
  /** 服务器当前时间（毫秒），用于校准本地计时参照点 */
  serverNowMs: number
}

/** 项目维度专注汇总（GET /api/projects/{projectId}/focus-summary，仅统计已完成会话，全历史） */
export interface FocusSummary {
  taskId: ID
  seconds: number
  count: number
}

/** 单任务专注记录（GET /api/pomodoros/by-task/{taskId}，全历史已完成会话） */
export interface TaskFocus {
  totalSeconds: number
  count: number
  sessions: PomodoroSession[]
}
