import { getData, postData, putData } from '@/shared/lib/http'
import type {
  Capability,
  CapabilityImportResult,
  CapabilityStatus,
  CapabilityType,
  SaveCapabilityRequest,
} from './types'

interface RawCapability {
  id: number
  type: CapabilityType
  name: string
  summary: string | null
  description: string | null
  sourceUrl: string | null
  installCommand: string | null
  content: string | null
  meta: Record<string, unknown> | null
  tags: string[] | null
  status: CapabilityStatus
  favorite: boolean | null
  sourcePath: string | null
  lastInstallTarget: string | null
  lastInstalledAt: string | null
  lastUsedAt: string | null
  createdAt: string
  updatedAt: string
}

function normalize(raw: RawCapability): Capability {
  return {
    id: String(raw.id),
    type: raw.type,
    name: raw.name,
    summary: raw.summary ?? '',
    description: raw.description ?? '',
    sourceUrl: raw.sourceUrl ?? '',
    installCommand: raw.installCommand ?? '',
    content: raw.content ?? '',
    meta: raw.meta ?? {},
    tags: raw.tags ?? [],
    status: raw.status,
    favorite: raw.favorite ?? false,
    sourcePath: raw.sourcePath,
    lastInstallTarget: raw.lastInstallTarget,
    lastInstalledAt: raw.lastInstalledAt,
    createdAt: raw.createdAt,
    updatedAt: raw.updatedAt,
  }
}

/** GET /api/capabilities：全量列表（收藏优先、最近更新） */
export async function listCapabilities(): Promise<Capability[]> {
  const raw = await getData<RawCapability[]>('/api/capabilities')
  return (raw ?? []).map(normalize)
}

/** POST /api/capabilities：新建 */
export async function createCapability(req: SaveCapabilityRequest): Promise<Capability> {
  return normalize(await postData<RawCapability>('/api/capabilities', req))
}

/** PUT /api/capabilities/{id}：全量更新 */
export async function updateCapability(id: string, req: SaveCapabilityRequest): Promise<Capability> {
  return normalize(await putData<RawCapability>(`/api/capabilities/${id}`, req))
}

/** POST /api/capabilities/{id}/delete：逻辑删除 */
export async function deleteCapability(id: string): Promise<void> {
  await postData<void>(`/api/capabilities/${id}/delete`)
}

/** POST /api/capabilities/batch-delete：批量逻辑删除，返回删除条数 */
export async function deleteCapabilities(ids: string[]): Promise<number> {
  return postData<number>('/api/capabilities/batch-delete', { ids: ids.map(Number) })
}

/** POST /api/capabilities/{id}/favorite：切换收藏 */
export async function toggleCapabilityFavorite(id: string): Promise<Capability> {
  return normalize(await postData<RawCapability>(`/api/capabilities/${id}/favorite`))
}

/** POST /api/capabilities/{id}/installed：记录一次安装目标 */
export async function markCapabilityInstalled(id: string, target: string): Promise<Capability> {
  return normalize(await postData<RawCapability>(`/api/capabilities/${id}/installed`, { target }))
}

/** POST /api/capabilities/import：批量导入（type + name 去重） */
export async function importCapabilities(items: SaveCapabilityRequest[]): Promise<CapabilityImportResult> {
  return postData<CapabilityImportResult>('/api/capabilities/import', { items })
}
