import { defineStore } from 'pinia'
import { ref } from 'vue'

const RECENT_VISITS_KEY = 'workbench.recentVisits'

export type RecentKind = 'issue' | 'requirement' | 'task' | 'note' | 'project' | 'resource'

export interface RecentVisit {
  kind: RecentKind
  id: string
  title: string
  subtitle: string
  path: string
  visitedAt: string
}

function readVisits(): RecentVisit[] {
  try {
    const parsed = JSON.parse(localStorage.getItem(RECENT_VISITS_KEY) || '[]')
    if (!Array.isArray(parsed)) return []
    return parsed.filter(
      (item): item is RecentVisit =>
        item &&
        typeof item === 'object' &&
        typeof item.kind === 'string' &&
        typeof item.id === 'string' &&
        typeof item.title === 'string' &&
        typeof item.subtitle === 'string' &&
        typeof item.path === 'string' &&
        typeof item.visitedAt === 'string',
    )
  } catch {
    return []
  }
}

export const useRecentStore = defineStore('recentVisits', () => {
  const visits = ref<RecentVisit[]>(readVisits())

  function record(entry: Omit<RecentVisit, 'visitedAt'>): void {
    const next: RecentVisit = { ...entry, visitedAt: new Date().toISOString() }
    visits.value = [next, ...visits.value.filter((item) => item.path !== entry.path)].slice(0, 12)
    localStorage.setItem(RECENT_VISITS_KEY, JSON.stringify(visits.value))
  }

  function remove(path: string): void {
    visits.value = visits.value.filter((item) => item.path !== path)
    localStorage.setItem(RECENT_VISITS_KEY, JSON.stringify(visits.value))
  }

  function clear(): void {
    visits.value = []
    localStorage.removeItem(RECENT_VISITS_KEY)
  }

  return { visits, record, remove, clear }
})
