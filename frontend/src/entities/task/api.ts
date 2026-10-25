import { http } from '@/shared/lib/http'
import { getData, postData, putData } from '@/shared/lib/http'
import type { FieldValue, TaskValues } from '@/shared/types'
import type {
  FieldPatchResult,
  MoveTaskInput,
  Task,
  TaskContent,
  TaskInput,
  UploadResult,
} from './types'

interface RawTask {
  id: number
  projectId: number
  parentId?: number | null
  title: string
  sort: number
  createdAt: string
  updatedAt: string
  hasContent?: boolean
  repeatRule?: string | null
  values: TaskValues
}

interface RawContent {
  markdown: string
  version: number
  updatedAt: string | null
}

function normalizeTask(raw: RawTask): Task {
  return {
    id: String(raw.id),
    projectId: String(raw.projectId),
    parentId: raw.parentId != null ? String(raw.parentId) : null,
    title: raw.title,
    sort: Number(raw.sort),
    createdAt: raw.createdAt,
    updatedAt: raw.updatedAt,
    hasContent: raw.hasContent === true,
    repeatRule: raw.repeatRule ?? null,
    values: raw.values ?? {},
  }
}

function normalizeContent(taskId: string, raw: RawContent): TaskContent {
  return {
    taskId,
    markdown: raw.markdown ?? '',
    version: raw.version ?? 0,
    updatedAt: raw.updatedAt ?? '',
  }
}

export const taskApi = {
  async list(projectId: string, viewId?: string): Promise<Task[]> {
    const raws = await getData<RawTask[]>(
      `/api/projects/${projectId}/tasks`,
      viewId ? { viewId } : undefined,
    )
    return raws.map(normalizeTask)
  },
  async create(projectId: string, input: TaskInput): Promise<Task> {
    const raw = await postData<RawTask>(`/api/projects/${projectId}/tasks`, input)
    return normalizeTask(raw)
  },
  async update(id: string, input: { title?: string }): Promise<Task> {
    const raw = await putData<RawTask>(`/api/tasks/${id}`, input)
    return normalizeTask(raw)
  },
  async setField(taskId: string, fieldId: string, value: FieldValue): Promise<FieldPatchResult> {
    // 用 POST：部分公司出口网络封禁 HTTP PATCH 方法
    return postData<FieldPatchResult>(`/api/tasks/${taskId}/fields/${fieldId}`, { value })
  },
  /** 设置/清除重复规则（rule 为 null 表示清除；非法值由后端 400 拒绝） */
  setRepeatRule(taskId: string, rule: 'daily' | 'weekly' | 'monthly' | null): Promise<void> {
    return postData<void>(`/api/tasks/${taskId}/repeat`, { rule })
  },
  move(input: MoveTaskInput): Promise<void> {
    return postData<void>('/api/tasks/move', input)
  },
  remove(id: string): Promise<void> {
    return postData<void>(`/api/tasks/${id}/delete`)
  },
  async getContent(taskId: string): Promise<TaskContent> {
    const raw = await getData<RawContent>(`/api/tasks/${taskId}/content`)
    return normalizeContent(taskId, raw)
  },
  async saveContent(
    taskId: string,
    markdown: string,
    expectedVersion: number,
  ): Promise<TaskContent> {
    const raw = await putData<RawContent>(`/api/tasks/${taskId}/content`, {
      markdown,
      expectedVersion,
    })
    return normalizeContent(taskId, raw)
  },
  upload(
    file: File,
    onProgress?: (percent: number) => void,
  ): Promise<UploadResult> {
    const form = new FormData()
    form.append('file', file)
    return http
      .post('/api/files/upload', form, {
        headers: { 'Content-Type': 'multipart/form-data' },
        onUploadProgress: (e) => {
          if (onProgress && e.total) onProgress(Math.round((e.loaded / e.total) * 100))
        },
      })
      .then((res) => {
        const body = res.data as { data: UploadResult }
        return body.data
      })
  },
}
