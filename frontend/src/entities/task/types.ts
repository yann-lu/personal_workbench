import type { FieldValue, ID, TaskValues } from '@/shared/types'

export interface Task {
  id: ID
  projectId: ID
  title: string
  sort: number
  createdAt: string
  updatedAt: string
  hasContent: boolean
  values: TaskValues
}

export interface TaskInput {
  title?: string
  afterTaskId?: ID | null
  values?: TaskValues
}

export interface TaskContent {
  taskId: ID
  markdown: string
  version: number
  updatedAt: string
}

export interface MoveTaskInput {
  taskId: ID
  projectId: ID
  afterTaskId: ID | null
  groupFieldId?: ID
  groupValue?: FieldValue
}

export interface FieldPatchResult {
  fieldId: ID
  value: FieldValue
}

export interface UploadResult {
  url: string
  width: number | null
  height: number | null
  name: string
}
