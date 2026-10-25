export type ProblemDifficulty = 'easy' | 'medium' | 'hard'

/** 题目（后端 ProblemVO；id 归一为 string，tags 由逗号串拆为数组） */
export interface Problem {
  id: string
  title: string
  platform: string | null
  url: string | null
  difficulty: ProblemDifficulty | null
  tags: string[]
  note: string | null
  /** 刷题日期 yyyy-MM-dd */
  solvedAt: string
  reviewCount: number
  /** 下次重刷日期 yyyy-MM-dd，null = 不在重刷队列 */
  nextReviewAt: string | null
}

/** GET /api/problems/stats */
export interface ProblemStats {
  total: number
  weekCount: number
  dueCount: number
}

/** POST /api/problems / PUT /api/problems/{id} 请求体（省略字段 = 交由后端缺省/置空） */
export interface SaveProblemRequest {
  title: string
  platform?: string
  url?: string
  difficulty?: ProblemDifficulty
  tags?: string[]
  note?: string
  /** yyyy-MM-dd，缺省 = 今天（后端） */
  solvedAt?: string
  /** 有值 = 加入重刷队列 */
  nextReviewAt?: string
}
