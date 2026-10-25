import { getData, postData } from '@/shared/lib/http'
import type { TagColor } from '@/shared/types'
import type {
  CheckinHabitRequest,
  Habit,
  HabitCheckinResult,
  HabitDay,
  HabitStats,
  HabitStatus,
  CreateHabitRequest,
} from './types'

interface RawDay {
  date: string
  status: string | null
  intensity: number | null
}

interface RawHabit {
  id: number
  name: string
  color: string
  checkedToday: boolean
  streak: number
  monthCount: number
  heatmap: RawDay[]
}

function normalizeDay(raw: RawDay): HabitDay {
  return {
    date: raw.date,
    status: (raw.status as HabitStatus | null) ?? null,
    intensity: raw.intensity ?? null,
  }
}

function normalizeHabit(raw: RawHabit): Habit {
  return {
    id: String(raw.id),
    name: raw.name,
    color: raw.color as TagColor,
    checkedToday: raw.checkedToday,
    streak: raw.streak,
    monthCount: raw.monthCount,
    heatmap: (raw.heatmap ?? []).map(normalizeDay),
  }
}

/** GET /api/habits：习惯列表（含统计与 84 天记录），按 created_at ASC */
export async function listHabits(): Promise<Habit[]> {
  const raw = await getData<RawHabit[]>('/api/habits')
  return (raw ?? []).map(normalizeHabit)
}

/** POST /api/habits：创建习惯，返回与列表同结构的 HabitVO */
export async function createHabit(req: CreateHabitRequest): Promise<Habit> {
  const raw = await postData<RawHabit>('/api/habits', req)
  return normalizeHabit(raw)
}

/** POST /api/habits/{id}/delete：删除习惯（逻辑删，公司网络封禁 DELETE 方法） */
export async function removeHabit(id: string): Promise<void> {
  await postData(`/api/habits/${id}/delete`)
}

/** POST /api/habits/{id}/checkin：done/skip 打卡（upsert），返回该日期最新状态 */
export async function checkinHabit(
  id: string,
  req: CheckinHabitRequest,
): Promise<HabitCheckinResult> {
  const raw = await postData<HabitCheckinResult>(`/api/habits/${id}/checkin`, req)
  return { date: raw.date, status: raw.status ?? null, intensity: raw.intensity ?? null }
}

/** POST /api/habits/{id}/uncheck：清除某日记录，返回该日期最新状态 */
export async function uncheckHabit(id: string, date: string): Promise<HabitCheckinResult> {
  return postData<HabitCheckinResult>(`/api/habits/${id}/uncheck`, { date })
}

/** GET /api/habits/{id}/stats：统计四件套（month=yyyy-MM，可空=本月） */
export async function getHabitStats(id: string, month?: string): Promise<HabitStats> {
  const query = month ? `?month=${encodeURIComponent(month)}` : ''
  return getData<HabitStats>(`/api/habits/${id}/stats${query}`)
}
