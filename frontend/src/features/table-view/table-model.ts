import type { Field, ViewConfig } from '@/shared/types'
import { applyFilters, applySorts, groupTasks, type GroupBucket } from '@/shared/lib/query'
import type { Task } from '@/entities/task/types'

export interface RowEntry {
  type: 'row'
  task: Task
  groupKey: string | null
  /** 嵌套深度：0=顶层任务 */
  depth: number
  hasChildren: boolean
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

/**
 * 构建表格扁平结构。
 * 无过滤条件时：全部顶层任务参与视图排序/分组，子任务始终跟随父任务，按 sort 递归展平。
 * 有过滤条件时：筛选对所有任务一视同仁——命中即展示、未命中即排除。
 * 命中的子任务会连同其祖先链一起展示（祖先仅作为层级上下文，不代表其自身满足条件）；
 * 未命中的子任务不会因为父任务命中而混入。排序/分组只作用于最终参与展示的顶层任务。
 * 折叠的任务行不插入子孙；父任务被逻辑删除等原因缺失时，其遗留子任务兜底为顶层。
 */
export function buildTableModel(
  tasks: Task[],
  fields: Field[],
  config: ViewConfig,
  collapsedTaskIds: Set<string>,
): TableModel {
  const resolver = (id: string): Field | undefined => fields.find((f) => f.id === id)

  const byId = new Map(tasks.map((t) => [t.id, t]))
  const conditions = config.filters.conditions

  let visibleIds: Set<string> | null = null
  let rootIds: Set<string>
  let filteredCount: number

  if (conditions.length === 0) {
    rootIds = new Set(
      tasks.filter((t) => !t.parentId || !byId.has(t.parentId)).map((t) => t.id),
    )
    filteredCount = rootIds.size
  } else {
    // 任意层级命中；命中集合再补上祖先链（命中的子任务需要父节点挂回树中展示）。
    // 未命中的子孙不纳入：筛选对每个任务独立判定，父任务命中不放行未命中子任务。
    const matched = applyFilters(tasks, conditions, config.filters.conjunction, resolver)
    const included = new Set<string>()
    for (const m of matched) {
      let current: Task | undefined = m
      while (current && !included.has(current.id)) {
        included.add(current.id)
        current = current.parentId ? byId.get(current.parentId) : undefined
      }
    }
    visibleIds = included
    rootIds = new Set(
      tasks
        .filter(
          (t) => included.has(t.id) && (!t.parentId || !included.has(t.parentId)),
        )
        .map((t) => t.id),
    )
    filteredCount = matched.length
  }

  const visibleTasks = visibleIds
    ? tasks.filter((t) => visibleIds!.has(t.id))
    : tasks
  const visibleById = new Map(visibleTasks.map((t) => [t.id, t]))
  const childrenByParent = new Map<string, Task[]>()
  for (const task of visibleTasks) {
    if (task.parentId && visibleById.has(task.parentId)) {
      const list = childrenByParent.get(task.parentId) ?? []
      list.push(task)
      childrenByParent.set(task.parentId, list)
    }
  }
  for (const list of childrenByParent.values()) {
    list.sort((a, b) => a.sort - b.sort)
  }

  const topLevel = visibleTasks.filter((t) => rootIds.has(t.id))
  const sorted = applySorts(topLevel, config.sorts)
  const buckets = groupTasks(sorted, config.groupBy)
  const collapsedGroups = new Set(config.groupCollapsed)

  const hasChildren = (task: Task): boolean =>
    (childrenByParent.get(task.id)?.length ?? 0) > 0

  const flat: FlatEntry[] = []
  const pushTask = (task: Task, depth: number, groupKey: string | null) => {
    flat.push({ type: 'row', task, groupKey, depth, hasChildren: hasChildren(task) })
    if (!collapsedTaskIds.has(task.id)) {
      for (const child of childrenByParent.get(task.id) ?? []) {
        pushTask(child, depth + 1, groupKey)
      }
    }
  }

  for (const bucket of buckets) {
    const key = bucket.key === null ? null : bucket.key
    const collapseKey = bucket.key ?? '__null__'
    flat.push({
      type: 'header',
      groupKey: key,
      count: bucket.tasks.length,
      tasks: bucket.tasks,
    })
    if (!collapsedGroups.has(collapseKey)) {
      for (const task of bucket.tasks) {
        pushTask(task, 0, key)
      }
    }
  }
  return { buckets, flat, filteredCount }
}

export function collapseKeyOf(groupKey: string | null): string {
  return groupKey ?? '__null__'
}
