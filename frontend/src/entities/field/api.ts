import { getData, postData, putData } from '@/shared/lib/http'
import type { FieldOption, FieldType } from '@/shared/types'
import type { Field, FieldInput } from './types'

interface RawField {
  id: number
  projectId: number
  name: string
  type: FieldType
  optionsJson: FieldOption[] | null
  isBuiltin: number
  width: number | null
  sort: number
  hiddenDefault: number
}

function normalize(raw: RawField): Field {
  return {
    id: String(raw.id),
    projectId: String(raw.projectId),
    name: raw.name,
    type: raw.type,
    options: Array.isArray(raw.optionsJson) ? raw.optionsJson : [],
    isBuiltin: raw.isBuiltin === 1,
    width: raw.width,
    sort: raw.sort,
    hiddenDefault: raw.hiddenDefault === 1,
  }
}

export const fieldApi = {
  async list(projectId: string): Promise<Field[]> {
    const raws = await getData<RawField[]>(`/api/projects/${projectId}/fields`)
    return raws.map(normalize)
  },
  async create(projectId: string, input: FieldInput): Promise<Field> {
    const raw = await postData<RawField>(`/api/projects/${projectId}/fields`, input)
    return normalize(raw)
  },
  async update(id: string, input: Partial<FieldInput>): Promise<Field> {
    const raw = await putData<RawField>(`/api/fields/${id}`, input)
    return normalize(raw)
  },
  move(id: string, afterFieldId: string | null): Promise<void> {
    return postData<void>(`/api/fields/${id}/move`, { afterFieldId })
  },
  remove(id: string): Promise<void> {
    return postData<void>(`/api/fields/${id}/delete`)
  },
}
