export type StewardCardKind = 'issue' | 'requirement' | 'task' | 'standalone' | 'project'

export interface StewardCard {
  kind: StewardCardKind
  id: number
  title: string
  status?: string
  statusTone?: 'neutral' | 'accent' | 'success' | 'warn'
  projectId: number | null
  meta?: string
  href: string
  dueDate?: string | null
  category?: string | null
  updatedAt?: string | null
  taskId?: number | null
  nextStep?: string | null
}

export interface StewardLink {
  kind: StewardCardKind
  id: number
  title: string
  href: string
}

export interface StewardDraftRelated {
  kind: 'issue' | 'requirement' | 'task' | 'standalone' | 'project'
  id: number
  title: string
  href: string
}

export interface StewardDraft {
  draftId: string
  kind: 'issue' | 'todo'
  title: string
  details: string | null
  projectId: number | null
  projectName: string | null
  related: StewardDraftRelated | null
  dueDate: string | null
  category: string | null
}

export interface StewardCount {
  label: string
  value: number
}

export interface StewardSource {
  label: string
  count: number
  api: string
}

export interface StewardScopeInfo {
  kind: 'project' | 'workspace'
  projectId: number | null
  label: string
}

export interface StewardChatResponse {
  mode: 'query' | 'timeline' | 'draft' | 'draft_cancelled' | 'reply' | 'handoff'
  reply: string
  scope: StewardScopeInfo
  cards: StewardCard[]
  counts: StewardCount[]
  sources: StewardSource[]
  draft: StewardDraft | null
  handoff?: {
    issueId: number
    title: string
    href: string
  } | null
  notice?: string
}

export interface StewardConfirmResponse {
  duplicate: boolean
  record: StewardCard
  links: StewardLink[]
  message: string
}

export interface StewardHealth {
  ready: boolean
  model: string
  mode: string
}

export interface StewardMessage {
  id: string
  role: 'user' | 'assistant'
  text: string
  createdAt: string
  status: 'ok' | 'loading' | 'error'
  response?: StewardChatResponse
  error?: string
  retryText?: string
}

export interface StewardDraftState {
  draft: StewardDraft
  status: 'pending' | 'confirming' | 'failed' | 'confirmed' | 'cancelled'
  attempted: boolean
  error?: string
  result?: StewardConfirmResponse
}

export interface StewardScopeSession {
  messages: StewardMessage[]
}
