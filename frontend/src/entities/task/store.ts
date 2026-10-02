import { defineStore } from 'pinia'
import { ref } from 'vue'
import { taskApi } from './api'
import type { FieldValue } from '@/shared/types'
import type { Task, TaskInput } from './types'

export const useTaskStore = defineStore('task', () => {
  const tasksByProject = ref<Record<string, Task[]>>({})

  async function loadFor(projectId: string, viewId?: string): Promise<Task[]> {
    const tasks = await taskApi.list(projectId, viewId)
    tasksByProject.value[projectId] = tasks
    return tasks
  }

  function tasks(projectId: string): Task[] {
    return tasksByProject.value[projectId] ?? []
  }

  function getTask(id: string): Task | undefined {
    for (const list of Object.values(tasksByProject.value)) {
      const found = list.find((t) => t.id === id)
      if (found) return found
    }
    return undefined
  }

  async function create(projectId: string, input: TaskInput): Promise<Task> {
    const task = await taskApi.create(projectId, input)
    const list = tasksByProject.value[projectId] ?? []
    list.push(task)
    tasksByProject.value[projectId] = list
    return task
  }

  async function rename(taskId: string, title: string): Promise<void> {
    const task = getTask(taskId)
    const previous = task?.title
    if (task) task.title = title
    try {
      const updated = await taskApi.update(taskId, { title })
      replaceTask(updated)
    } catch (err) {
      if (task && previous !== undefined) task.title = previous
      throw err
    }
  }

  async function setFieldValue(
    taskId: string,
    fieldId: string,
    value: FieldValue,
  ): Promise<void> {
    const task = getTask(taskId)
    const previous = task?.values[fieldId]
    if (task) task.values[fieldId] = value
    try {
      const result = await taskApi.setField(taskId, fieldId, value)
      const current = getTask(taskId)
      if (current) current.values[fieldId] = result.value
    } catch (err) {
      if (task) task.values[fieldId] = previous ?? null
      throw err
    }
  }

  async function remove(taskId: string): Promise<void> {
    await taskApi.remove(taskId)
    for (const [pid, list] of Object.entries(tasksByProject.value)) {
      tasksByProject.value[pid] = list.filter((t) => t.id !== taskId)
    }
  }

  function replaceTask(updated: Task) {
    const list = tasksByProject.value[updated.projectId]
    if (!list) return
    const idx = list.findIndex((t) => t.id === updated.id)
    if (idx >= 0) list[idx] = updated
  }

  function upsertLocal(task: Task) {
    const list = tasksByProject.value[task.projectId] ?? []
    const idx = list.findIndex((t) => t.id === task.id)
    if (idx >= 0) list[idx] = task
    else list.push(task)
    tasksByProject.value[task.projectId] = list
  }

  return {
    tasksByProject,
    loadFor,
    tasks,
    getTask,
    create,
    rename,
    setFieldValue,
    remove,
    upsertLocal,
  }
})
