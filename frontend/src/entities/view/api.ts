import { deleteData, getData, postData, putData } from '@/shared/lib/http'
import type { ViewConfig, ViewType } from '@/shared/types'
import type { View, ViewInput } from './types'

interface RawView {
  id: number
  projectId: number
  name: string
  type: ViewType
  configJson: ViewConfig
  sort: number
  createdAt: string
}

function normalize(raw: RawView): View {
  return {
    id: String(raw.id),
    projectId: String(raw.projectId),
    name: raw.name,
    type: raw.type,
    config: raw.configJson,
    sort: raw.sort,
    createdAt: raw.createdAt,
  }
}

export const viewApi = {
  async list(projectId: string): Promise<View[]> {
    const raws = await getData<RawView[]>(`/api/projects/${projectId}/views`)
    return raws.map(normalize)
  },
  async create(projectId: string, input: ViewInput): Promise<View> {
    const raw = await postData<RawView>(`/api/projects/${projectId}/views`, input)
    return normalize(raw)
  },
  async update(id: string, input: { name?: string; config?: ViewConfig }): Promise<View> {
    const raw = await putData<RawView>(`/api/views/${id}`, input)
    return normalize(raw)
  },
  remove(id: string): Promise<void> {
    return deleteData<void>(`/api/views/${id}`)
  },
}
