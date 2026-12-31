/** 今日视图单条任务（GET /api/today 行；id 口径与全站一致：前端一律 string） */
export interface TodayTask {
  id: string
  projectId: string
  /** 项目颜色快照（TagColor 名或 null；展示兜底用，最新值以 project store 为准） */
  projectColor: string | null
  title: string
  /** 项目内置 status 字段 id，行内完成 POST 该字段的完成选项 */
  statusFieldId: string
  /** 项目 status 字段的完成选项 id（role=done），行内完成时 POST 该值 */
  doneOptionId: string
  /** 项目 status 字段的待办选项 id（role=todo），撤销完成时 POST 该值 */
  todoOptionId: string | null
  /** 截止时间，后端输出形如 2026-10-04T00:00:00+08:00 的 ISO 文本 */
  dueDate: string | null
  /** 仅已完成分组返回：完成时间 */
  completedAt?: string | null
}

export type StandaloneCategory = 'temp' | 'test' | 'followup' | ''

/** 无项目独立任务：复用收件箱表，按安排日期进入今天/遗留/之后 */
export interface StandaloneTask {
  id: string
  title: string
  scheduledDate: string
  category: StandaloneCategory
  completed: boolean
  completedAt: string | null
}

export interface StandaloneTaskInput {
  title: string
  scheduledDate: string | null
  category: Exclude<StandaloneCategory, ''> | null
}

/** 今日视图数据：项目到期任务与无项目独立任务统一分组返回 */
export interface TodayData {
  overdue: TodayTask[]
  today: TodayTask[]
  standaloneOverdue: StandaloneTask[]
  standaloneToday: StandaloneTask[]
  standaloneUpcoming: StandaloneTask[]
  standaloneCompleted: StandaloneTask[]
  completedProject: TodayTask[]
}
