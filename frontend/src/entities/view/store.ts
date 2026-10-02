import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { viewApi } from './api'
import type { ViewConfig } from '@/shared/types'
import type { View, ViewInput } from './types'

export const useViewStore = defineStore('view', () => {
  const viewsByProject = ref<Record<string, View[]>>({})

  async function loadFor(projectId: string): Promise<View[]> {
    const views = await viewApi.list(projectId)
    viewsByProject.value[projectId] = views
    return views
  }

  function views(projectId: string): View[] {
    return (viewsByProject.value[projectId] ?? []).slice().sort((a, b) => a.sort - b.sort)
  }

  function getView(id: string): View | undefined {
    for (const list of Object.values(viewsByProject.value)) {
      const found = list.find((v) => v.id === id)
      if (found) return found
    }
    return undefined
  }

  function defaultView(projectId: string): View | undefined {
    return views(projectId)[0]
  }

  async function create(projectId: string, input: ViewInput): Promise<View> {
    const view = await viewApi.create(projectId, input)
    const list = viewsByProject.value[projectId] ?? []
    list.push(view)
    viewsByProject.value[projectId] = list
    return view
  }

  async function rename(id: string, name: string): Promise<void> {
    const updated = await viewApi.update(id, { name })
    replaceView(updated)
  }

  async function saveConfig(id: string, config: ViewConfig): Promise<void> {
    const updated = await viewApi.update(id, { config })
    replaceView(updated)
  }

  async function duplicate(view: View): Promise<View> {
    return create(view.projectId, {
      name: `${view.name} 副本`,
      type: view.type,
      config: structuredClone(toPlainConfig(view.config)),
    })
  }

  async function remove(id: string): Promise<void> {
    await viewApi.remove(id)
    for (const [pid, list] of Object.entries(viewsByProject.value)) {
      viewsByProject.value[pid] = list.filter((v) => v.id !== id)
    }
  }

  function replaceView(updated: View) {
    const list = viewsByProject.value[updated.projectId]
    if (!list) return
    const idx = list.findIndex((v) => v.id === updated.id)
    if (idx >= 0) list[idx] = updated
  }

  const count = computed(() =>
    Object.fromEntries(
      Object.entries(viewsByProject.value).map(([pid, list]) => [pid, list.length]),
    ),
  )

  return {
    viewsByProject,
    count,
    loadFor,
    views,
    getView,
    defaultView,
    create,
    rename,
    saveConfig,
    duplicate,
    remove,
  }
})

function toPlainConfig(config: ViewConfig): ViewConfig {
  return JSON.parse(JSON.stringify(config)) as ViewConfig
}
