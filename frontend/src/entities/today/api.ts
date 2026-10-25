import { getData } from '@/shared/lib/http'
import type { TodayData, TodayTask } from './types'

/** 后端原始行：数字 id，前端统一转 string */
interface RawTodayTask {
  id: number
  projectId: number
  projectColor: string | null
  title: string
  statusFieldId: number
  doneOptionId: string
  dueDate: string
}

interface RawTodayData {
  overdue: RawTodayTask[]
  today: RawTodayTask[]
}

function normalizeTask(raw: RawTodayTask): TodayTask {
  return {
    id: String(raw.id),
    projectId: String(raw.projectId),
    projectColor: raw.projectColor,
    title: raw.title,
    statusFieldId: String(raw.statusFieldId),
    doneOptionId: raw.doneOptionId,
    dueDate: raw.dueDate,
  }
}

/** GET /api/today：跨项目聚合逾期 + 今日到期的未完成任务 */
export async function fetchToday(): Promise<TodayData> {
  const raw = await getData<RawTodayData>('/api/today')
  return {
    overdue: (raw.overdue ?? []).map(normalizeTask),
    today: (raw.today ?? []).map(normalizeTask),
  }
}
