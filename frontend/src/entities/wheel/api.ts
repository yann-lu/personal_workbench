import { getData, postData, putData } from '@/shared/lib/http'
import type { ID } from '@/shared/types'
import type { Wheel, WheelDetail, WheelItem, WheelRecord } from './types'

interface RawWheel {
  id: number
  name: string
  itemCount: number
  lastSpinAt: string | null
  lastSpinTitle: string | null
}

interface RawItem {
  id: number
  taskId: number
  title: string
}

interface RawRecord {
  id: number
  wheelId: number
  taskId: number
  taskTitle: string
  itemCount: number
  items: string[] | null
  createdAt: string
}

interface RawDetail {
  id: number
  name: string
  items: RawItem[]
  records: RawRecord[]
}

function normalizeWheel(raw: RawWheel): Wheel {
  return {
    id: String(raw.id),
    name: raw.name,
    itemCount: raw.itemCount,
    lastSpinAt: raw.lastSpinAt ?? null,
    lastSpinTitle: raw.lastSpinTitle ?? null,
  }
}

function normalizeRecord(raw: RawRecord): WheelRecord {
  return {
    id: String(raw.id),
    taskId: String(raw.taskId),
    taskTitle: raw.taskTitle,
    itemCount: raw.itemCount,
    items: raw.items ?? [],
    createdAt: raw.createdAt,
  }
}

function normalizeDetail(raw: RawDetail): WheelDetail {
  return {
    id: String(raw.id),
    name: raw.name,
    items: (raw.items ?? []).map((i) => ({ id: String(i.id), taskId: String(i.taskId), title: i.title })),
    records: (raw.records ?? []).map(normalizeRecord),
  }
}

/** GET /api/wheels：转盘列表（含任务数与最近一次结果），按创建时间升序 */
export async function listWheels(): Promise<Wheel[]> {
  const raw = await getData<RawWheel[]>('/api/wheels')
  return (raw ?? []).map(normalizeWheel)
}

/** POST /api/wheels：创建转盘 */
export async function createWheel(name: string): Promise<Wheel> {
  return normalizeWheel(await postData<RawWheel>('/api/wheels', { name }))
}

/** GET /api/wheels/{id}：详情（参与任务 + 最近 50 条记录） */
export async function getWheelDetail(id: ID): Promise<WheelDetail> {
  return normalizeDetail(await getData<RawDetail>(`/api/wheels/${id}`))
}

/** PUT /api/wheels/{id}：重命名 */
export async function renameWheel(id: ID, name: string): Promise<void> {
  await putData(`/api/wheels/${id}`, { name })
}

/** POST /api/wheels/{id}/delete：删除转盘（逻辑删，公司网络封禁 DELETE 方法） */
export async function removeWheel(id: ID): Promise<void> {
  await postData(`/api/wheels/${id}/delete`)
}

/** PUT /api/wheels/{id}/items：全量替换参与任务（去重保序），返回替换后的条目 */
export async function setWheelItems(id: ID, taskIds: ID[]): Promise<WheelItem[]> {
  const raw = await putData<RawItem[]>(`/api/wheels/${id}/items`, { taskIds: taskIds.map(Number) })
  return (raw ?? []).map((i) => ({ id: String(i.id), taskId: String(i.taskId), title: i.title }))
}

/** POST /api/wheels/{id}/spin：转一次（服务端随机 + 落记录），返回本次结果 */
export async function spinWheel(id: ID): Promise<WheelRecord> {
  return normalizeRecord(await postData<RawRecord>(`/api/wheels/${id}/spin`))
}
