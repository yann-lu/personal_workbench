import { deleteData, getData, postData, putData } from '@/shared/lib/http'
import type { TagColor } from '@/shared/types'
import type { Project, ProjectInput } from './types'

interface RawProject {
  id: number
  name: string
  icon: string | null
  color: TagColor | null
  sort: number
  archived: number
  createdAt: string
  updatedAt: string
}

function normalize(raw: RawProject): Project {
  return {
    id: String(raw.id),
    name: raw.name,
    icon: raw.icon,
    color: raw.color,
    sort: raw.sort,
    archived: raw.archived === 1,
    createdAt: raw.createdAt,
    updatedAt: raw.updatedAt,
  }
}

export const projectApi = {
  async list(includeArchived = true): Promise<Project[]> {
    const raws = await getData<RawProject[]>('/api/projects', { includeArchived })
    return raws.map(normalize)
  },
  async create(input: ProjectInput): Promise<Project> {
    const raw = await postData<RawProject>('/api/projects', input)
    return normalize(raw)
  },
  async update(id: string, input: Partial<ProjectInput>): Promise<Project> {
    const raw = await putData<RawProject>(`/api/projects/${id}`, input)
    return normalize(raw)
  },
  async setArchived(id: string, archived: boolean): Promise<Project> {
    const raw = await postData<RawProject>(`/api/projects/${id}/archive`, { archived })
    return normalize(raw)
  },
  remove(id: string): Promise<void> {
    return deleteData<void>(`/api/projects/${id}`)
  },
}
