/** 复盘模块：日记（daily）与周报（weekly），同 kind + entryDate 唯一（保存即覆盖） */

export type JournalKind = 'daily' | 'weekly'

/** 列表项（不含正文） */
export interface JournalItem {
  id: string
  kind: JournalKind
  /** yyyy-MM-dd：日记 = 当天，周报 = 周一 */
  entryDate: string
  title: string | null
  updatedAt: string
}

/** 条目详情（含正文） */
export interface JournalDetail extends JournalItem {
  content: string
  /** 每日评估：产出 1-4，可空 */
  impact?: number | null
  /** 每日评估：状态 1-3，可空 */
  energy?: number | null
}

/** 完成的任务（汇总展示与周报分组用） */
export interface JournalTask {
  id: string
  projectId: string
  title: string
  projectColor: string | null
  /** 完成时间 ISO 文本，日记页显示 HH:mm */
  doneAt: string | null
  /** 父任务 ID，顶层任务为 null */
  parentId: string | null
  /** 父任务标题，子任务前缀展示 */
  parentTitle: string | null
}

/** 某天的自动汇总：完成任务 + 专注 + 番茄 + 激励统计 */
export interface JournalContext {
  date: string
  completedCount: number
  completedTasks: JournalTask[]
  focusSeconds: number
  pomodoroCount: number
  /** 连续产出天数（今天未完成则从昨天起算） */
  streak: number
  /** 近 7 天完成数 */
  weekCount: number
}

/** 周报草稿里一天的数据 */
export interface JournalDay {
  date: string
  focusSeconds: number
  pomodoroCount: number
  completedCount: number
}

/** 周报草稿里按项目聚合的完成任务 */
export interface JournalProject {
  projectId: string
  name: string
  projectColor: string | null
  count: number
}

/** GET /api/journal/week-draft 返回的周聚合数据 */
export interface JournalWeekDraft {
  weekStart: string
  days: JournalDay[]
  completedTasks: JournalTask[]
  projects: JournalProject[]
}

/** POST /api/journal 请求体（kind + entryDate upsert） */
export interface SaveJournalRequest {
  kind: JournalKind
  entryDate: string
  title?: string
  content: string
  impact?: number | null
  energy?: number | null
}
