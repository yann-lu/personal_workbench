import { getData, postData } from '@/shared/lib/http'
import type { ID, PageData } from '@/shared/types'
import type {
  FocusSummary,
  PomodoroActiveSnapshot,
  PomodoroManualCreateRequest,
  PomodoroSession,
  PomodoroSessionPageFilter,
  PomodoroSessionSummary,
  PomodoroStartRequest,
  PomodoroStats,
  PomodoroStatsRange,
  TaskFocus,
} from './types'

interface RawPomodoroSession {
  id: number
  taskId: number | null
  mode: number
  plannedSeconds: number | null
  elapsedSeconds?: number
  status: number
  startedAt: string
  pausedAt: string | null
  endedAt: string | null
}

interface RawPomodoroSessionSummary {
  id: number
  taskId: number | null
  mode: number
  status: number
  plannedSeconds: number | null
  elapsedSeconds: number
  startedAt: string
  endedAt: string | null
}

interface RawPomodoroStats {
  range: string
  rangeStart: string | null
  todaySeconds: number
  todayCount: number
  totalSeconds: number
  totalCount: number
  focusDays: number
  interruptedCount: number
  avgSessionSeconds: number
  maxSessionSeconds: number
  streakCurrent: number
  streakLongest: number
  allTimeSeconds: number
  allTimeCount: number
  daily: { date: string; seconds: number; count: number }[]
  hourDist: { hour: number; seconds: number; count: number }[]
  weekdayDist: { weekday: number; seconds: number; count: number }[]
  projectStats: { projectId: number; seconds: number; count: number }[]
  taskTop: { taskId: number; seconds: number; count: number }[]
}

interface RawFocusSummary {
  taskId: number
  seconds: number
  count: number
}

/** by-task 会话字段与 /page 一致；时长字段后端为 actualSeconds（兼容 elapsedSeconds） */
interface RawTaskFocusSession {
  id: number
  taskId: number | null
  mode: number
  status: number
  plannedSeconds: number | null
  elapsedSeconds?: number
  actualSeconds?: number
  startedAt: string
  pausedAt?: string | null
  endedAt: string | null
}

interface RawTaskFocus {
  totalSeconds: number
  count: number
  sessions: RawTaskFocusSession[]
}

function normalizeSession(raw: RawPomodoroSession): PomodoroSession {
  return {
    id: String(raw.id),
    taskId: raw.taskId == null ? null : String(raw.taskId),
    mode: raw.mode === 1 ? 1 : raw.mode === 3 ? 3 : 2,
    plannedSeconds: raw.plannedSeconds ?? null,
    elapsedSeconds: raw.elapsedSeconds ?? 0,
    status: raw.status === 2 ? 2 : raw.status === 3 ? 3 : 1,
    startedAt: raw.startedAt,
    pausedAt: raw.pausedAt || null,
    endedAt: raw.endedAt || null,
  }
}

function normalizeSummary(raw: RawPomodoroSessionSummary): PomodoroSessionSummary {
  return {
    id: String(raw.id),
    taskId: raw.taskId == null ? null : String(raw.taskId),
    mode: raw.mode === 1 ? 1 : raw.mode === 3 ? 3 : 2,
    status: raw.status === 2 ? 2 : raw.status === 3 ? 3 : 1,
    plannedSeconds: raw.plannedSeconds ?? null,
    elapsedSeconds: raw.elapsedSeconds ?? 0,
    startedAt: raw.startedAt,
    endedAt: raw.endedAt || null,
  }
}

function toMillis(value: string | number): number {
  return typeof value === 'number' ? value : Date.parse(value)
}

export const pomodoroApi = {
  async start(req: PomodoroStartRequest): Promise<PomodoroSession> {
    const body: Record<string, unknown> = { mode: req.mode }
    if (req.taskId != null) body.taskId = req.taskId
    if (req.plannedSeconds != null) body.plannedSeconds = req.plannedSeconds
    const raw = await postData<RawPomodoroSession>('/api/pomodoros', body)
    return normalizeSession(raw)
  },
  /** 无进行中会话时后端 data=null */
  async getActive(): Promise<PomodoroActiveSnapshot | null> {
    const raw = await getData<(RawPomodoroSession & { serverNow?: string | number }) | null>(
      '/api/pomodoros/active',
    )
    if (!raw) return null
    const { serverNow, ...rest } = raw
    return {
      session: normalizeSession(rest),
      serverNowMs: serverNow == null ? Date.now() : toMillis(serverNow),
    }
  },
  async pause(id: ID): Promise<PomodoroSession> {
    const raw = await postData<RawPomodoroSession>(`/api/pomodoros/${id}/pause`)
    return normalizeSession(raw)
  },
  async resume(id: ID): Promise<PomodoroSession> {
    const raw = await postData<RawPomodoroSession>(`/api/pomodoros/${id}/resume`)
    return normalizeSession(raw)
  },
  async finish(id: ID, status: 2 | 3): Promise<PomodoroSession> {
    const raw = await postData<RawPomodoroSession>(`/api/pomodoros/${id}/finish`, { status })
    return normalizeSession(raw)
  },
  /** 手动补录一条已完成专注（mode=3，不经计时器），同口径进统计 */
  async createManual(req: PomodoroManualCreateRequest): Promise<PomodoroSession> {
    const body: Record<string, unknown> = {
      startedAt: req.startedAt,
      durationMinutes: req.durationMinutes,
    }
    if (req.taskId != null) body.taskId = Number(req.taskId)
    const raw = await postData<RawPomodoroSession>('/api/pomodoros/manual', body)
    return normalizeSession(raw)
  },
  /** filter 全部可选：mode/status 为枚举值，from/to 为 yyyy-MM-dd（含边界） */
  async page(
    pageNumber: number,
    size: number,
    filter?: PomodoroSessionPageFilter,
  ): Promise<PageData<PomodoroSessionSummary>> {
    const raw = await getData<PageData<RawPomodoroSessionSummary>>('/api/pomodoros/page', {
      page: pageNumber,
      size,
      ...(filter?.mode != null ? { mode: filter.mode } : {}),
      ...(filter?.status != null ? { status: filter.status } : {}),
      ...(filter?.from ? { from: filter.from } : {}),
      ...(filter?.to ? { to: filter.to } : {}),
    })
    return {
      records: raw.records.map(normalizeSummary),
      total: raw.total,
      page: raw.page,
      size: raw.size,
    }
  },
  async stats(range: PomodoroStatsRange = 'week'): Promise<PomodoroStats> {
    const raw = await getData<RawPomodoroStats>('/api/pomodoros/stats', { range })
    // 后端回显 range 为裸 string，非法值收敛为 week（与后端兜底一致）
    const validRanges: PomodoroStatsRange[] = ['today', 'week', 'month', 'last30', 'last90', 'all']
    const echoRange = validRanges.includes(raw.range as PomodoroStatsRange)
      ? (raw.range as PomodoroStatsRange)
      : 'week'
    const normalizeStat = (item: { seconds: number | undefined; count: number | undefined }) => ({
      seconds: item.seconds ?? 0,
      count: item.count ?? 0,
    })
    return {
      range: echoRange,
      rangeStart: raw.rangeStart ?? null,
      todaySeconds: raw.todaySeconds ?? 0,
      todayCount: raw.todayCount ?? 0,
      totalSeconds: raw.totalSeconds ?? 0,
      totalCount: raw.totalCount ?? 0,
      focusDays: raw.focusDays ?? 0,
      interruptedCount: raw.interruptedCount ?? 0,
      avgSessionSeconds: raw.avgSessionSeconds ?? 0,
      maxSessionSeconds: raw.maxSessionSeconds ?? 0,
      streakCurrent: raw.streakCurrent ?? 0,
      streakLongest: raw.streakLongest ?? 0,
      allTimeSeconds: raw.allTimeSeconds ?? 0,
      allTimeCount: raw.allTimeCount ?? 0,
      daily: (raw.daily ?? []).map((item) => ({ date: item.date, ...normalizeStat(item) })),
      hourDist: (raw.hourDist ?? []).map((item) => ({ hour: item.hour, ...normalizeStat(item) })),
      weekdayDist: (raw.weekdayDist ?? []).map((item) => ({
        weekday: item.weekday,
        ...normalizeStat(item),
      })),
      projectStats: (raw.projectStats ?? []).map((item) => ({
        projectId: String(item.projectId),
        ...normalizeStat(item),
      })),
      taskTop: (raw.taskTop ?? []).map((item) => ({
        taskId: String(item.taskId),
        ...normalizeStat(item),
      })),
    }
  },
  /** 项目维度专注汇总（仅已完成会话、全历史），供表格“专注”虚拟列使用 */
  async fetchFocusSummary(projectId: ID): Promise<FocusSummary[]> {
    const raw = await getData<RawFocusSummary[] | null>(`/api/projects/${projectId}/focus-summary`)
    return (raw ?? []).map((item) => ({
      taskId: String(item.taskId),
      seconds: Number(item.seconds ?? 0),
      count: Number(item.count ?? 0),
    }))
  },
  /** 单任务专注记录（全历史已完成会话），供任务详情“专注记录”卡片使用 */
  async fetchTaskFocus(taskId: ID): Promise<TaskFocus> {
    const raw = await getData<RawTaskFocus>(`/api/pomodoros/by-task/${taskId}`)
    return {
      totalSeconds: Number(raw.totalSeconds ?? 0),
      count: Number(raw.count ?? 0),
      sessions: (raw.sessions ?? []).map((session) =>
        normalizeSession({
          id: session.id,
          taskId: session.taskId,
          mode: session.mode,
          status: session.status,
          plannedSeconds: session.plannedSeconds,
          elapsedSeconds: session.actualSeconds ?? session.elapsedSeconds ?? 0,
          startedAt: session.startedAt,
          pausedAt: session.pausedAt ?? null,
          endedAt: session.endedAt,
        }),
      ),
    }
  },
}
