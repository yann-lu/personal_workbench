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
  /** 截止时间，后端输出形如 2026-10-04T00:00:00+08:00 的 ISO 文本 */
  dueDate: string
}

/** 今日视图数据：逾期（今天 0 点前到期）+ 今日（[今天 0 点, 明天 0 点) 到期） */
export interface TodayData {
  overdue: TodayTask[]
  today: TodayTask[]
}
