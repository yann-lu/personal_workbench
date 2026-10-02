import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { projectApi } from './api'
import type { Project, ProjectInput } from './types'

export const useProjectStore = defineStore('project', () => {
  const projects = ref<Project[]>([])
  const loaded = ref(false)
  const loading = ref(false)

  const active = computed(() => projects.value.filter((p) => !p.archived))
  const archived = computed(() => projects.value.filter((p) => p.archived))

  async function load(force = false): Promise<Project[]> {
    if (loaded.value && !force) return projects.value
    loading.value = true
    try {
      projects.value = await projectApi.list(true)
      loaded.value = true
      return projects.value
    } finally {
      loading.value = false
    }
  }

  async function create(input: ProjectInput): Promise<Project> {
    const project = await projectApi.create(input)
    projects.value.push(project)
    return project
  }

  async function update(id: string, input: Partial<ProjectInput>): Promise<void> {
    const updated = await projectApi.update(id, input)
    const idx = projects.value.findIndex((p) => p.id === id)
    if (idx >= 0) projects.value[idx] = updated
  }

  async function toggleArchived(id: string): Promise<void> {
    const current = projects.value.find((p) => p.id === id)
    if (!current) return
    const next = !current.archived
    await projectApi.setArchived(id, next)
    current.archived = next
  }

  async function remove(id: string): Promise<void> {
    await projectApi.remove(id)
    projects.value = projects.value.filter((p) => p.id !== id)
  }

  function getById(id: string): Project | undefined {
    return projects.value.find((p) => p.id === id)
  }

  return {
    projects,
    loaded,
    loading,
    active,
    archived,
    load,
    create,
    update,
    toggleArchived,
    remove,
    getById,
  }
})
