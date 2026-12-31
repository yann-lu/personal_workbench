import { getData, postData, putData } from '@/shared/lib/http'
import type { StandaloneTask, StandaloneTaskInput, TodayData, TodayTask } from './types'

/** 后端原始行：数字 id，前端统一转 string */
interface RawTodayTask {
  id: number
  projectId: number
  projectColor: string | null
  title: string
  statusFieldId: number
  doneOptionId: string
  todoOptionId: string | null
  dueDate: string | null
}

interface RawStandaloneTask {
  id: number
  title: string
  scheduledDate: string
  category: string | null
  completed: boolean
  completedAt: string | null
}

interface RawTodayData {
  overdue: RawTodayTask[]
  today: RawTodayTask[]
  standaloneOverdue?: RawStandaloneTask[]
  standaloneToday?: RawStandaloneTask[]
  standaloneUpcoming?: RawStandaloneTask[]
  standaloneCompleted?: RawStandaloneTask[]
  completedProject?: RawTodayTask[]
}

function normalizeTask(raw: RawTodayTask): TodayTask {
  return {
    id: String(raw.id),
    projectId: String(raw.projectId),
    projectColor: raw.projectColor,
    title: raw.title,
    statusFieldId: String(raw.statusFieldId),
    doneOptionId: raw.doneOptionId,
    todoOptionId: raw.todoOptionId,
    dueDate: raw.dueDate,
  }
}

function normalizeStandalone(raw: RawStandaloneTask): StandaloneTask {
  return {
    id: String(raw.id),
    title: raw.title,
    scheduledDate: raw.scheduledDate,
    category: (raw.category || '') as StandaloneTask['category'],
    completed: Boolean(raw.completed),
    completedAt: raw.completedAt,
  }
}

/** GET /api/today：跨项目聚合逾期 + 今日到期的未完成任务 */
export async function fetchToday(): Promise<TodayData> {
  const raw = await getData<RawTodayData>('/api/today')
  return {
    overdue: (raw.overdue ?? []).map(normalizeTask),
    today: (raw.today ?? []).map(normalizeTask),
    standaloneOverdue: (raw.standaloneOverdue ?? []).map(normalizeStandalone),
    standaloneToday: (raw.standaloneToday ?? []).map(normalizeStandalone),
    standaloneUpcoming: (raw.standaloneUpcoming ?? []).map(normalizeStandalone),
    standaloneCompleted: (raw.standaloneCompleted ?? []).map(normalizeStandalone),
    completedProject: (raw.completedProject ?? []).map(normalizeTask),
  }
}

export async function createStandaloneTask(input: StandaloneTaskInput): Promise<StandaloneTask> {
  const raw = await postData<RawStandaloneTask>('/api/today/standalone', input)
  return normalizeStandalone(raw)
}

export async function updateStandaloneTask(
  id: string,
  input: StandaloneTaskInput,
): Promise<StandaloneTask> {
  const raw = await putData<RawStandaloneTask>(`/api/today/standalone/${id}`, input)
  return normalizeStandalone(raw)
}

export async function completeStandaloneTask(id: string): Promise<StandaloneTask> {
  const raw = await postData<RawStandaloneTask>(`/api/today/standalone/${id}/complete`)
  return normalizeStandalone(raw)
}

export async function reopenStandaloneTask(id: string): Promise<StandaloneTask> {
  const raw = await postData<RawStandaloneTask>(`/api/today/standalone/${id}/reopen`)
  return normalizeStandalone(raw)
}

export async function convertStandaloneTask(
  id: string,
  projectId: string,
): Promise<{ taskId: string; projectId: string }> {
  const raw = await postData<{ taskId: number; projectId: number }>(
    `/api/today/standalone/${id}/convert`,
    { projectId: Number(projectId) },
  )
  return { taskId: String(raw.taskId), projectId: String(raw.projectId) }
}
