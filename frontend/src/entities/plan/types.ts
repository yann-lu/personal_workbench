/** 每日计划里挑中的任务（backend ReminderService content.picks） */
export interface PlanPick {
  taskId: string
  projectId: string
  projectName: string
  title: string
  /** 主线 | 轮换 */
  reason: string
}

/** 早计划的工作区候选（周一至周五才有） */
export interface PlanWorkCandidate {
  taskId: string
  projectId: string
  title: string
  doing: boolean
}

export interface PlanWork {
  remindText: string
  candidates: PlanWorkCandidate[]
}

/** WIP 超限提醒 */
export interface PlanWip {
  count: number
  limit: number
  tasks: Array<{ taskId: string; projectId: string; projectName: string; title: string }>
}

/** 早上计划 content（GET /api/daily-plans/today → morning.content） */
export interface MorningPlanContent {
  weekend: boolean
  picks: PlanPick[]
  work?: PlanWork | null
  wip?: PlanWip | null
}

/** 晚计划按项目完成度 */
export interface PlanProjectStat {
  projectName: string
  done: number
  total: number
}

export interface PlanFocus {
  taskId: string
  projectId: string
  projectName: string
  title: string
}

/** 晚上计划 content */
export interface EveningPlanContent {
  byProject: PlanProjectStat[]
  focus?: PlanFocus | null
  allDone: boolean
}

export interface DailyPlan<C> {
  id: string
  kind: 'morning' | 'evening'
  planDate: string
  generatedAt: string
  content: C
}

export interface TodayPlanData {
  morning: DailyPlan<MorningPlanContent> | null
  evening: DailyPlan<EveningPlanContent> | null
}
