import { defineStore } from 'pinia'
import { ref } from 'vue'
import { fieldApi } from './api'
import type { Field, FieldInput } from './types'

export const useFieldStore = defineStore('field', () => {
  const fieldsByProject = ref<Record<string, Field[]>>({})

  async function loadFor(projectId: string): Promise<Field[]> {
    const fields = await fieldApi.list(projectId)
    fieldsByProject.value[projectId] = fields
    return fields
  }

  function fields(projectId: string): Field[] {
    return fieldsByProject.value[projectId] ?? []
  }

  function getField(projectId: string, fieldId: string): Field | undefined {
    return fields(projectId).find((f) => f.id === fieldId)
  }

  async function create(projectId: string, input: FieldInput): Promise<Field> {
    const field = await fieldApi.create(projectId, input)
    pushField(projectId, field)
    return field
  }

  async function update(
    projectId: string,
    fieldId: string,
    input: Partial<FieldInput>,
  ): Promise<void> {
    const updated = await fieldApi.update(fieldId, input)
    const list = fieldsByProject.value[projectId] ?? []
    const idx = list.findIndex((f) => f.id === fieldId)
    if (idx >= 0) list[idx] = updated
  }

  async function remove(projectId: string, fieldId: string): Promise<void> {
    await fieldApi.remove(fieldId)
    fieldsByProject.value[projectId] = (fieldsByProject.value[projectId] ?? []).filter(
      (f) => f.id !== fieldId,
    )
  }

  function pushField(projectId: string, field: Field) {
    const list = fieldsByProject.value[projectId] ?? []
    list.push(field)
    fieldsByProject.value[projectId] = list
  }

  return {
    fieldsByProject,
    loadFor,
    fields,
    getField,
    create,
    update,
    remove,
  }
})
