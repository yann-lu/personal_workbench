import { getData, postData } from '@/shared/lib/http'
import type {
  DailyPlan,
  EveningPlanContent,
  MorningPlanContent,
  TodayPlanData,
} from './types'

/** 后端原始行：数字 id，前端统一转 string */
interface RawDailyPlan {
  id: number
  kind: string
  planDate: string
  generatedAt: string
  content: unknown
}

function normalize<T>(raw: RawDailyPlan | null): DailyPlan<T> | null {
  if (!raw) return null
  return {
    id: String(raw.id),
    kind: raw.kind as DailyPlan<T>['kind'],
    planDate: raw.planDate,
    generatedAt: raw.generatedAt,
    content: raw.content as T,
  }
}

/** GET /api/daily-plans/today：早上计划缺失时后端会懒生成 */
export async function fetchTodayPlan(): Promise<TodayPlanData> {
  const raw = await getData<{ morning: RawDailyPlan | null; evening: RawDailyPlan | null }>(
    '/api/daily-plans/today',
  )
  return {
    morning: normalize<MorningPlanContent>(raw.morning ?? null),
    evening: normalize<EveningPlanContent>(raw.evening ?? null),
  }
}

/** POST /api/daily-plans/generate/{kind}：手动强制重算 */
export async function generatePlan(kind: 'morning' | 'evening'): Promise<void> {
  await postData(`/api/daily-plans/generate/${kind}`)
}
