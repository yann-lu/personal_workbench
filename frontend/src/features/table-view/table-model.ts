import type { Field, ViewConfig } from '@/shared/types'
import { applyFilters, applySorts, groupTasks, type GroupBucket } from '@/shared/lib/query'
import type { Task } from '@/entities/task/types'

export interface RowEntry {
  type: 'row'
  task: Task
  groupKey: string | null
}
export interface HeaderEntry {
  type: 'header'
  groupKey: string | null
  count: number
  tasks: Task[]
}
export type FlatEntry = RowEntry | HeaderEntry

export interface TableModel {
  buckets: GroupBucket[]
  flat: FlatEntry[]
  filteredCount: number
}

export function buildTableModel(
  tasks: Task[],
  fields: Field[],
  config: ViewConfig,
): TableModel {
  const resolver = (id: string): Field | undefined => fields.find((f) => f.id === id)
  const filtered = applyFilters(
    tasks,
    config.filters.conditions,
    config.filters.conjunction,
    resolver,
  )
  const sorted = applySorts(filtered, config.sorts)
  const buckets = groupTasks(sorted, config.groupBy)
  const collapsed = new Set(config.groupCollapsed)

  const flat: FlatEntry[] = []
  for (const bucket of buckets) {
    const key = bucket.key === null ? null : bucket.key
    const collapseKey = bucket.key ?? '__null__'
    flat.push({
      type: 'header',
      groupKey: key,
      count: bucket.tasks.length,
      tasks: bucket.tasks,
    })
    if (!collapsed.has(collapseKey)) {
      for (const task of bucket.tasks) {
        flat.push({ type: 'row', task, groupKey: key })
      }
    }
  }
  return { buckets, flat, filteredCount: filtered.length }
}

export function collapseKeyOf(groupKey: string | null): string {
  return groupKey ?? '__null__'
}
