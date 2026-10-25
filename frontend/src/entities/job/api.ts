import { getData, postData, putData } from '@/shared/lib/http'
import { STAGE_ORDER } from './types'
import type { Job, JobStage, SaveJobRequest } from './types'

/** 后端原始结构：数字 id（写法参照 entities/problem/api.ts） */
interface RawJob {
  id: number | string
  company: string
  position: string | null
  stage: string
  appliedAt: string
  note: string | null
  updatedAt: string
}

/** stage 白名单外（脏数据）回退到 applied，保证卡片一定落在某一列 */
function toStage(raw: string): JobStage {
  return (STAGE_ORDER as string[]).includes(raw) ? (raw as JobStage) : 'applied'
}

function normalizeJob(raw: RawJob): Job {
  return {
    id: String(raw.id),
    company: raw.company,
    position: raw.position ?? null,
    stage: toStage(raw.stage),
    appliedAt: raw.appliedAt,
    note: raw.note ?? null,
    updatedAt: raw.updatedAt,
  }
}

/** GET /api/jobs：全量，按 updated_at DESC（看板内沿用该顺序） */
export async function listJobs(): Promise<Job[]> {
  const raw = await getData<RawJob[]>('/api/jobs')
  return (raw ?? []).map(normalizeJob)
}

/** POST /api/jobs：缺省 stage=applied、appliedAt=今天（后端） */
export async function createJob(req: SaveJobRequest): Promise<Job> {
  const raw = await postData<RawJob>('/api/jobs', req)
  return normalizeJob(raw)
}

/** PUT /api/jobs/{id}：全字段更新（拖拽换阶段也必须传完整卡片数据，见 SaveJobRequest） */
export async function updateJob(id: string, req: SaveJobRequest): Promise<Job> {
  const raw = await putData<RawJob>(`/api/jobs/${id}`, req)
  return normalizeJob(raw)
}

/** POST /api/jobs/{id}/delete：逻辑删（公司网络封禁 DELETE 方法） */
export async function removeJob(id: string): Promise<void> {
  await postData(`/api/jobs/${id}/delete`)
}
