import type { Field, FieldOption, FieldValue } from '@/shared/types'

export function findOption(field: Field, optionId: string): FieldOption | undefined {
  return field.options.find((o) => o.id === optionId)
}

export function isEmptyValue(value: FieldValue | undefined): boolean {
  if (value === null || value === undefined) return true
  if (typeof value === 'string') return value.length === 0
  if (Array.isArray(value)) return value.length === 0
  return false
}

export function asArray(value: FieldValue | undefined): string[] {
  if (Array.isArray(value)) return value
  if (value === null || value === undefined) return []
  return [String(value)]
}

export function groupKeyValue(value: FieldValue | undefined): string | null {
  if (isEmptyValue(value)) return null
  if (Array.isArray(value)) return value.length ? value.join(',') : null
  return String(value)
}

export function compareValues(a: FieldValue | undefined, b: FieldValue | undefined): number {
  if (isEmptyValue(a) && isEmptyValue(b)) return 0
  if (isEmptyValue(a)) return 1
  if (isEmptyValue(b)) return -1
  if (typeof a === 'number' && typeof b === 'number') return a - b
  return String(a).localeCompare(String(b), 'zh-Hans-CN')
}

export function displayValue(value: FieldValue | undefined): string {
  if (isEmptyValue(value)) return ''
  if (Array.isArray(value)) return value.join(', ')
  return String(value)
}
