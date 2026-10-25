import type { FieldType } from '@/shared/types'
import type { Field } from './types'

const TYPE_LABELS: Record<FieldType, string> = {
  text: '文本',
  longtext: '长文本',
  number: '数字',
  select: '单选',
  multi_select: '多选',
  date: '日期',
  member: '人员',
  checkbox: '勾选',
  focus: '专注',
}

export function fieldTypeLabel(type: FieldType): string {
  return TYPE_LABELS[type] ?? type
}

const BUILTIN_LABELS: Record<string, string> = {
  title: '任务名',
  status: '状态',
  priority: '优先级',
  assignee: '负责人',
  start_date: '开始日期',
  due_date: '截止日期',
  description: '描述',
}

export function fieldLabel(field: Pick<Field, 'name' | 'isBuiltin'>): string {
  if (field.isBuiltin && BUILTIN_LABELS[field.name]) return BUILTIN_LABELS[field.name]
  return field.name
}
