import { getData, postData } from '@/shared/lib/http'
import type {
  JournalContext,
  JournalDetail,
  JournalItem,
  JournalKind,
  JournalTask,
  JournalWeekDraft,
  SaveJournalRequest,
} from './types'

/** 后端原始结构：数字 id，前端统一转 string（写法参照 entities/today/api.ts） */
interface RawJournalTask {
  id: number
  projectId: number
  title: string
  projectColor: string | null
  doneAt: string | null
  parentId: number | null
  parentTitle: string | null
}

interface RawJournalItem {
  id: number
  kind: JournalKind
  entryDate: string
  title: string | null
  updatedAt: string
}

interface RawJournalDetail extends RawJournalItem {
  content: string
}

interface RawJournalContext {
  date: string
  completedCount: number
  completedTasks: RawJournalTask[]
  focusSeconds: number
  pomodoroCount: number
  streak: number
  weekCount: number
}

interface RawJournalDay {
  date: string
  focusSeconds: number
  pomodoroCount: number
  completedCount: number
}

interface RawJournalProject {
  projectId: number
  name: string
  projectColor: string | null
  count: number
}

interface RawJournalWeekDraft {
  weekStart: string
  days: RawJournalDay[]
  completedTasks: RawJournalTask[]
  projects: RawJournalProject[]
}

function normalizeTask(raw: RawJournalTask): JournalTask {
  return {
    id: String(raw.id),
    projectId: String(raw.projectId),
    title: raw.title,
    projectColor: raw.projectColor,
    doneAt: raw.doneAt,
    parentId: raw.parentId == null ? null : String(raw.parentId),
    parentTitle: raw.parentTitle,
  }
}

function normalizeItem(raw: RawJournalItem): JournalItem {
  return {
    id: String(raw.id),
    kind: raw.kind,
    entryDate: raw.entryDate,
    title: raw.title,
    updatedAt: raw.updatedAt,
  }
}

function normalizeDetail(raw: RawJournalDetail): JournalDetail {
  return { ...normalizeItem(raw), content: raw.content }
}

/** GET /api/journal?kind=&month=yyyy-MM：当月条目列表 */
export async function listJournal(kind: JournalKind, month: string): Promise<JournalItem[]> {
  const raw = await getData<RawJournalItem[]>('/api/journal', { kind, month })
  return (raw ?? []).map(normalizeItem)
}

/** GET /api/journal/entry/{id}：条目详情（含 content） */
export async function getJournalEntry(id: string): Promise<JournalDetail> {
  const raw = await getData<RawJournalDetail>(`/api/journal/entry/${id}`)
  return normalizeDetail(raw)
}

/** GET /api/journal/context?date=yyyy-MM-dd：某天完成任务 / 专注 / 番茄汇总 */
export async function fetchJournalContext(date: string): Promise<JournalContext> {
  const raw = await getData<RawJournalContext>('/api/journal/context', { date })
  return {
    date: raw.date,
    completedCount: raw.completedCount,
    completedTasks: (raw.completedTasks ?? []).map(normalizeTask),
    focusSeconds: raw.focusSeconds,
    pomodoroCount: raw.pomodoroCount,
    streak: raw.streak ?? 0,
    weekCount: raw.weekCount ?? 0,
  }
}

/** GET /api/journal/week-draft?start=yyyy-MM-dd（必须周一）：周报聚合数据 */
export async function fetchJournalWeekDraft(start: string): Promise<JournalWeekDraft> {
  const raw = await getData<RawJournalWeekDraft>('/api/journal/week-draft', { start })
  return {
    weekStart: raw.weekStart,
    days: raw.days ?? [],
    completedTasks: (raw.completedTasks ?? []).map(normalizeTask),
    projects: (raw.projects ?? []).map((p) => ({
      projectId: String(p.projectId),
      name: p.name,
      projectColor: p.projectColor,
      count: p.count,
    })),
  }
}

/** POST /api/journal：保存条目（kind + entryDate upsert），返回详情 */
export async function saveJournal(req: SaveJournalRequest): Promise<JournalDetail> {
  const raw = await postData<RawJournalDetail>('/api/journal', req)
  return normalizeDetail(raw)
}
