import type { FieldOption, FieldType, ID } from '@/shared/types'

export interface Field {
  id: ID
  projectId: ID
  name: string
  type: FieldType
  options: FieldOption[]
  isBuiltin: boolean
  width: number | null
  sort: number
  hiddenDefault: boolean
}

export interface FieldInput {
  name: string
  type: FieldType
  options?: FieldOption[]
  width?: number | null
  hiddenDefault?: boolean
}
