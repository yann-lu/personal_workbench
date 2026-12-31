import type { StandaloneCategory, StandaloneTask, TodayTask } from '@/entities/today/types'

export type TaskGroup = 'overdue' | 'today' | 'upcoming' | 'completed'

export interface UnifiedTaskRow {
  key: string
  group: TaskGroup
  source: 'standalone' | 'project'
  title: string
  overdue: boolean
  dateLabel: string
  category: StandaloneCategory
  projectName: string
  completed: boolean
  standalone: StandaloneTask | null
  project: TodayTask | null
}

function shortDate(value: string): string {
  const match = /^(\d{4})-(\d{2})-(\d{2})/.exec(value)
  return match ? `${Number(match[2])}月${Number(match[3])}日` : value
}

function completedTime(value: string | null): string {
  if (!value) return ''
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return ''
  return new Intl.DateTimeFormat('zh-CN', { hour: '2-digit', minute: '2-digit' }).format(date)
}

function standaloneDateLabel(task: StandaloneTask, todayText: string, group: TaskGroup): string {
  if (group === 'completed') return task.completedAt ? `完成于 ${completedTime(task.completedAt)}` : '已完成'
  if (task.scheduledDate === todayText) return '今天'
  if (task.scheduledDate < todayText) return `逾期 · ${shortDate(task.scheduledDate)}`
  return shortDate(task.scheduledDate)
}

function projectDateLabel(task: TodayTask, todayText: string, group: TaskGroup): string {
  if (group === 'completed') return '已完成'
  if (!task.dueDate) return '已到期'
  const date = task.dueDate.slice(0, 10)
  if (date === todayText) return '今天'
  if (date < todayText) return `逾期 · ${shortDate(date)}`
  return shortDate(date)
}

export function standaloneRow(
  task: StandaloneTask,
  todayText: string,
  group: TaskGroup,
): UnifiedTaskRow {
  return {
    key: `standalone-${task.id}`,
    group,
    source: 'standalone',
    title: task.title,
    overdue: group === 'overdue',
    dateLabel: standaloneDateLabel(task, todayText, group),
    category: task.category,
    projectName: '',
    completed: group === 'completed',
    standalone: task,
    project: null,
  }
}

export function projectRow(
  task: TodayTask,
  todayText: string,
  group: TaskGroup,
  projectName: string,
): UnifiedTaskRow {
  return {
    key: `project-${task.id}`,
    group,
    source: 'project',
    title: task.title,
    overdue: group === 'overdue',
    dateLabel: projectDateLabel(task, todayText, group),
    category: '',
    projectName,
    completed: group === 'completed',
    standalone: null,
    project: task,
  }
}
