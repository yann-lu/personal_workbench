import type { Field } from '@/entities/field/types'
import type { View } from '@/entities/view/types'
export type { Field, View }

export type ID = string

export interface ApiEnvelope<T> {
  code: number
  message: string
  data: T
}

export interface PageData<T> {
  records: T[]
  total: number
  page: number
  size: number
}

export type FieldType =
  | 'text'
  | 'longtext'
  | 'number'
  | 'select'
  | 'multi_select'
  | 'date'
  | 'member'
  | 'checkbox'
  // 仅前端虚拟类型：专注时长只读列（数据来自 /focus-summary 汇总接口，后端无此字段类型，不可创建/编辑）
  | 'focus'

export interface FieldOption {
  id: ID
  name: string
  color: TagColor
  /** 仅内置 status 字段：todo=新任务默认状态，done=完成状态 */
  role?: 'todo' | 'done'
}

export type TagColor =
  | 'gray'
  | 'red'
  | 'orange'
  | 'amber'
  | 'green'
  | 'teal'
  | 'blue'
  | 'purple'

export type Density = 'compact' | 'comfortable' | 'cozy'
export type ViewType = 'table' | 'board' | 'calendar'
export type SortDir = 'asc' | 'desc'
export type FilterOp =
  | 'eq'
  | 'ne'
  | 'contains'
  | 'notContains'
  | 'in'
  | 'notIn'
  | 'isEmpty'
  | 'gt'
  | 'lt'
  | 'dateBetween'
  | 'dateWithin'

export type DateWithinValue = 'today' | 'thisWeek' | 'thisMonth'

export interface SortRule {
  fieldId: ID
  dir: SortDir
}

export interface FilterCondition {
  fieldId: ID
  op: FilterOp
  value?: unknown
}

export interface FilterGroup {
  conjunction: 'and' | 'or'
  conditions: FilterCondition[]
}

export interface BoardConfig {
  groupFieldId: ID | null
  cardFields: ID[]
}

export interface ViewConfig {
  groupBy: ID | null
  groupCollapsed: string[]
  sorts: SortRule[]
  filters: FilterGroup
  visibleFields: ID[] | null
  fieldWidths: Record<string, number>
  board: BoardConfig
  /** 日历视图按哪个 date 字段分桶，缺省取第一个 type==='date' 的字段 */
  calendar?: { dateFieldId?: string | null }
  density: Density
  showSubtaskCount?: boolean
}

export type FieldValue = string | number | null | string[]

export type TaskValues = Record<ID, FieldValue>
