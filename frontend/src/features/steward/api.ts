import { isAxiosError } from 'axios'
import { http } from '@/shared/lib/http'
import type { ApiEnvelope } from '@/shared/types'
import type {
  StewardChatResponse,
  StewardConfirmResponse,
  StewardTracker,
} from './types'

export interface StewardHistoryItem {
  role: 'user' | 'assistant'
  text: string
}

export interface StewardPreviousResult {
  kind: 'issue' | 'requirement' | 'task' | 'standalone'
  id: number
}

export interface StewardFocusRecord {
  kind: 'issue' | 'requirement' | 'task' | 'standalone'
  id: number
}

export interface StewardChatPayload {
  input: string
  scope: { projectId: number | null }
  history: StewardHistoryItem[]
  previousResults: StewardPreviousResult[]
  focusRecord: StewardFocusRecord | null
  tracker: StewardTracker
  activeDraft: {
    draftId: string
    kind: 'issue' | 'todo'
    title: string
    details: string | null
    projectId: number | null
    related: { kind: string; id: number } | null
    dueDate: string | null
    category: string | null
  } | null
}

export interface StewardConfirmPayload {
  draftId: string
  scope: { projectId: number | null }
  draft: {
    kind: 'issue' | 'todo'
    title: string
    details: string | null
    projectId: number | null
    related: { kind: string; id: number } | null
    dueDate: string | null
    category: string | null
  }
}

export const CLOUD_MODEL_UNCONFIGURED_MESSAGE =
  '当前公网入口未配置模型服务，请在本机打开 https://127.0.0.1:18443/steward 使用 AI 管家；手动管理功能不受影响'

export function stewardErrorMessage(error: unknown): string {
  if (isAxiosError(error)) {
    const body = error.response?.data as { message?: string } | undefined
    if (body && typeof body.message === 'string' && body.message.trim()) return body.message
    if (error.code === 'ECONNABORTED') return '工作台助手响应超时，请稍后重试'
    if (!error.response) return '未连接本机工作台助手网关，请确认网关已启动后重试'
    return `工作台助手服务暂时不可用（HTTP ${error.response.status}）`
  }
  if (error instanceof Error && error.message) return error.message
  return '工作台助手暂时不可用，请稍后重试'
}

export const stewardApi = {
  async chat(payload: StewardChatPayload): Promise<StewardChatResponse> {
    const response = await http.post<ApiEnvelope<StewardChatResponse>>(
      '/api/steward/chat',
      payload,
      { timeout: 90_000, silentError: true },
    )
    return response.data.data
  },
  async confirm(payload: StewardConfirmPayload): Promise<StewardConfirmResponse> {
    const response = await http.post<ApiEnvelope<StewardConfirmResponse>>(
      '/api/steward/confirm',
      payload,
      { timeout: 60_000, silentError: true },
    )
    return response.data.data
  },
}
