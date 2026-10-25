import { getData, postData, putData } from '@/shared/lib/http'
import type { Problem, ProblemDifficulty, ProblemStats, SaveProblemRequest } from './types'

/** 后端原始结构：数字 id、tags 为逗号分隔串（写法参照 entities/habit/api.ts） */
interface RawProblem {
  id: number | string
  title: string
  platform: string | null
  url: string | null
  difficulty: string | null
  tags: string | null
  note: string | null
  solvedAt: string
  reviewCount: number
  nextReviewAt: string | null
}

function normalizeProblem(raw: RawProblem): Problem {
  return {
    id: String(raw.id),
    title: raw.title,
    platform: raw.platform ?? null,
    url: raw.url ?? null,
    difficulty: (raw.difficulty ?? null) as ProblemDifficulty | null,
    tags: (raw.tags ?? '')
      .split(',')
      .map((t) => t.trim())
      .filter(Boolean),
    note: raw.note ?? null,
    solvedAt: raw.solvedAt,
    reviewCount: raw.reviewCount ?? 0,
    nextReviewAt: raw.nextReviewAt ?? null,
  }
}

/**
 * GET /api/problems?scope=all|review
 * review = next_review_at ≤ 今天，按 next_review_at ASC；all = 按 solved_at DESC
 */
export async function listProblems(scope: 'all' | 'review'): Promise<Problem[]> {
  const raw = await getData<RawProblem[]>('/api/problems', { scope })
  return (raw ?? []).map(normalizeProblem)
}

/** GET /api/problems/stats：{total, weekCount(本周 solved_at), dueCount} */
export async function fetchProblemStats(): Promise<ProblemStats> {
  const raw = await getData<Partial<ProblemStats>>('/api/problems/stats')
  return {
    total: raw?.total ?? 0,
    weekCount: raw?.weekCount ?? 0,
    dueCount: raw?.dueCount ?? 0,
  }
}

/** POST /api/problems：缺省 solvedAt=今天（后端） */
export async function createProblem(req: SaveProblemRequest): Promise<Problem> {
  const raw = await postData<RawProblem>('/api/problems', req)
  return normalizeProblem(raw)
}

/** PUT /api/problems/{id}：全字段更新 */
export async function updateProblem(id: string, req: SaveProblemRequest): Promise<Problem> {
  const raw = await putData<RawProblem>(`/api/problems/${id}`, req)
  return normalizeProblem(raw)
}

/** POST /api/problems/{id}/delete：逻辑删（公司网络封禁 DELETE 方法） */
export async function removeProblem(id: string): Promise<void> {
  await postData(`/api/problems/${id}/delete`)
}

/** POST /api/problems/{id}/review：复盘一次，返回顺延后的下次重刷日期 */
export async function reviewProblem(id: string): Promise<{ nextReviewAt: string }> {
  return postData<{ nextReviewAt: string }>(`/api/problems/${id}/review`)
}
