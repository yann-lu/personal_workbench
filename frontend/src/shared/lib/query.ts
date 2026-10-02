import {
  endOfMonth,
  endOfWeek,
  endOfDay,
  isWithinInterval,
  startOfDay,
  startOfMonth,
  startOfWeek,
} from 'date-fns'
import type {
  Field,
  FieldValue,
  FilterCondition,
  SortRule,
} from '@/shared/types'
import { compareValues, displayValue, isEmptyValue } from './values'
import type { Task } from '@/entities/task/types'

export interface GroupBucket {
  key: string | null
  tasks: Task[]
}

function toDate(value: FieldValue | undefined): Date | null {
  if (isEmptyValue(value)) return null
  const d = new Date(String(value))
  return Number.isNaN(d.getTime()) ? null : d
}

function matchCondition(task: Task, cond: FilterCondition, field: Field | undefined): boolean {
  const value = task.values[cond.fieldId]
  const text = displayValue(value).toLowerCase()
  const expected = cond.value

  switch (cond.op) {
    case 'eq':
      return Array.isArray(value)
        ? value.includes(String(expected))
        : text === String(expected ?? '').toLowerCase()
    case 'ne':
      return Array.isArray(value)
        ? !value.includes(String(expected))
        : text !== String(expected ?? '').toLowerCase()
    case 'contains':
      return text.includes(String(expected ?? '').toLowerCase())
    case 'notContains':
      return !text.includes(String(expected ?? '').toLowerCase())
    case 'in': {
      const list = Array.isArray(expected) ? expected.map(String) : String(expected ?? '').split(',')
      return asOptionIds(value).some((v) => list.includes(v))
    }
    case 'notIn': {
      const list = Array.isArray(expected) ? expected.map(String) : String(expected ?? '').split(',')
      return !asOptionIds(value).some((v) => list.includes(v))
    }
    case 'isEmpty':
      return isEmptyValue(value)
    case 'gt': {
      if (field?.type === 'date') {
        const d = toDate(value)
        const e = new Date(String(expected))
        return !!d && d.getTime() > e.getTime()
      }
      return typeof value === 'number' && Number(expected) !== undefined && value > Number(expected)
    }
    case 'lt': {
      if (field?.type === 'date') {
        const d = toDate(value)
        const e = new Date(String(expected))
        return !!d && d.getTime() < e.getTime()
      }
      return typeof value === 'number' && value < Number(expected)
    }
    case 'dateBetween': {
      const d = toDate(value)
      if (!d || !Array.isArray(expected) || expected.length !== 2) return false
      return isWithinInterval(d, {
        start: new Date(String(expected[0])),
        end: new Date(String(expected[1])),
      })
    }
    case 'dateWithin': {
      const d = toDate(value)
      if (!d) return false
      const now = new Date()
      if (expected === 'today') {
        return isWithinInterval(d, { start: startOfDay(now), end: endOfDay(now) })
      }
      if (expected === 'thisWeek') {
        return isWithinInterval(d, { start: startOfWeek(now), end: endOfWeek(now) })
      }
      if (expected === 'thisMonth') {
        return isWithinInterval(d, { start: startOfMonth(now), end: endOfMonth(now) })
      }
      return false
    }
    default:
      return true
  }
}

function asOptionIds(value: FieldValue | undefined): string[] {
  if (Array.isArray(value)) return value
  if (isEmptyValue(value)) return []
  return [String(value)]
}

export function applyFilters(
  tasks: Task[],
  conditions: FilterCondition[],
  conjunction: 'and' | 'or',
  fieldResolver: (id: string) => Field | undefined,
): Task[] {
  if (conditions.length === 0) return tasks
  return tasks.filter((task) => {
    const results = conditions.map((c) => matchCondition(task, c, fieldResolver(c.fieldId)))
    return conjunction === 'and' ? results.every(Boolean) : results.some(Boolean)
  })
}

export function applySorts(tasks: Task[], sorts: SortRule[]): Task[] {
  if (sorts.length === 0) {
    return tasks.slice().sort((a, b) => a.sort - b.sort)
  }
  return tasks.slice().sort((a, b) => {
    for (const rule of sorts) {
      const cmp = compareValues(a.values[rule.fieldId], b.values[rule.fieldId])
      if (cmp !== 0) return rule.dir === 'asc' ? cmp : -cmp
    }
    return a.sort - b.sort
  })
}

export function groupTasks(tasks: Task[], groupBy: string | null): GroupBucket[] {
  if (!groupBy) return [{ key: null, tasks }]
  const map = new Map<string, GroupBucket>()
  for (const task of tasks) {
    const raw = task.values[groupBy]
    let key: string | null = null
    if (!isEmptyValue(raw)) {
      key = Array.isArray(raw) ? (raw.length ? raw.join('|') : null) : String(raw)
    }
    const existing = map.get(key ?? '__null__')
    if (existing) existing.tasks.push(task)
    else map.set(key ?? '__null__', { key, tasks: [task] })
  }
  return [...map.values()]
}
