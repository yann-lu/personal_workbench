/** 求职阶段：8 个固定值（后端 JobService.STAGES 白名单一致） */
export type JobStage = 'applied' | 'written' | 'first' | 'second' | 'third' | 'hr' | 'offer' | 'closed'

/** 看板列顺序：投递 → 笔试 → 三轮面试 → HR 面 → Offer / 已结束（spec §3.1 固定，不可配置） */
export const STAGE_ORDER: JobStage[] = ['applied', 'written', 'first', 'second', 'third', 'hr', 'offer', 'closed']

/** 阶段中文映射（看板列头 / 表单下拉共用） */
export const STAGE_LABELS: Record<JobStage, string> = {
  applied: '投递中',
  written: '笔试',
  first: '一面',
  second: '二面',
  third: '三面',
  hr: 'HR 面',
  offer: 'Offer',
  closed: '已结束',
}

/** 投递记录（id 由 api 层归一为 string） */
export interface Job {
  id: string
  company: string
  position: string | null
  stage: JobStage
  /** yyyy-MM-dd */
  appliedAt: string
  /** 面经要点、最近进展 */
  note: string | null
  updatedAt: string
}

/**
 * POST/PUT 请求体：company 必填。
 * PUT 为全量更新语义——可空字段（position/appliedAt/note）传 undefined 由后端清空，
 * 拖拽换阶段时必须携带完整卡片数据（卡片数据在手，见 JobsPage.onDrop）。
 */
export interface SaveJobRequest {
  company: string
  position?: string
  stage?: JobStage
  appliedAt?: string
  note?: string
}
