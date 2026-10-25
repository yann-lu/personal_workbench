import type { FieldValue, ID, TaskValues } from '@/shared/types'

export interface Task {
  id: ID
  projectId: ID
  /** 父任务 ID，null 表示顶层任务 */
  parentId: ID | null
  title: string
  sort: number
  createdAt: string
  updatedAt: string
  hasContent: boolean
  /** 重复规则：daily / weekly / monthly，null 表示不重复 */
  repeatRule: string | null
  values: TaskValues
}

export interface TaskInput {
  title?: string
  afterTaskId?: ID | null
  /** 创建子任务时传入父任务 ID */
  parentId?: ID | null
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
