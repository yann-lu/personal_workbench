import { getData, postData, putData } from '@/shared/lib/http'
import type { InboxItem } from './types'

interface RawInboxItem {
  id: number
  title: string
  done: boolean
  convertedProjectId: number | null
  convertedTaskId: number | null
  createdAt: string
}

function normalizeInboxItem(raw: RawInboxItem): InboxItem {
  return {
    id: String(raw.id),
    title: raw.title,
    done: raw.done,
    convertedProjectId: raw.convertedProjectId === null ? null : String(raw.convertedProjectId),
    convertedTaskId: raw.convertedTaskId === null ? null : String(raw.convertedTaskId),
    createdAt: raw.createdAt,
  }
}

/** 未处理（done=0）条目，按创建时间倒序 */
export async function listInbox(): Promise<InboxItem[]> {
  const raws = await getData<RawInboxItem[]>('/api/inbox')
  return raws.map(normalizeInboxItem)
}

export async function createInboxItem(title: string): Promise<InboxItem> {
  const raw = await postData<RawInboxItem>('/api/inbox', { title })
  return normalizeInboxItem(raw)
}

export async function renameInboxItem(id: string, title: string): Promise<void> {
  await putData<void>(`/api/inbox/${id}`, { title })
}

export async function removeInboxItem(id: string): Promise<void> {
  await postData<void>(`/api/inbox/${id}/delete`)
}

/** 转为项目下任务；成功后条目在后端标记 done，从列表消失 */
export async function convertInboxItem(id: string, projectId: string): Promise<{ taskId: string }> {
  const raw = await postData<{ taskId: number }>(`/api/inbox/${id}/convert`, {
    projectId: Number(projectId),
  })
  return { taskId: String(raw.taskId) }
}
