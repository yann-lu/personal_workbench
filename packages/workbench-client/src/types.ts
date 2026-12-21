export interface IssueRecord {
  id: number
  title: string
  occurredAt: string | null
  systemName: string | null
  environment: string | null
  symptom: string | null
  impact: string | null
  steps: string | null
  rootCause: string | null
  resolution: string | null
  reviewAction: string | null
  status: string
  taskId: number | null
  projectId: number | null
  localRef: string | null
  occurrenceCount: number
  lastSeenAt: string | null
  createdAt: string
  updatedAt: string
}

export interface IssueTimelineEntry {
  id: number
  kind: string
  content: string
  createdAt: string
}

export interface IssueDetail {
  issue: IssueRecord
  timeline: IssueTimelineEntry[]
}

export interface RecordIssueInput {
  idempotencyKey: string
  title: string
  occurredAt?: string | null
  systemName?: string | null
  environment?: string | null
  symptom?: string | null
  impact?: string | null
  steps?: string | null
  rootCause?: string | null
  resolution?: string | null
  reviewAction?: string | null
  status?: string
  taskId?: number | null
  localRef?: string | null
  timelineNote?: string | null
}

export interface UpdateIssueInput {
  title?: string
  occurredAt?: string | null
  systemName?: string | null
  environment?: string | null
  symptom?: string | null
  impact?: string | null
  appendSteps?: string | null
  rootCause?: string | null
  resolution?: string | null
  reviewAction?: string | null
  status?: string
  taskId?: number | null
  localRef?: string | null
  timelineNote?: string | null
  recordOccurrence?: boolean
}

export interface RecordIssueResult {
  issue: IssueDetail
  created: boolean
}

export interface SearchIssuesParams {
  q?: string
  systemName?: string
  status?: string
  from?: string
  to?: string
  taskId?: number
}

export interface ApiEnvelope<T> {
  code: number
  message: string
  data: T
}

export interface LoginResult {
  token: string
  user: { id: number; username: string; nickname: string | null }
}

export interface AiTokenCreated {
  id: number
  name: string
  token: string
  tokenPrefix: string
  createdAt: string
}

export interface ProjectPick {
  id: number
  name: string
}

export interface RequirementLinkSummary {
  id: number
  title: string
  context: string | null
}

export interface RequirementDetail {
  taskId: number
  projectId: number
  projectName: string
  title: string
  requirementUrl: string | null
  background: string
  goal: string
  acceptance: string
  nextStep: string | null
  relatedDocs: string
  localRef: string | null
  statusOptionId: string | null
  statusName: string | null
  updatedAt: string
  linkedIssues: RequirementLinkSummary[]
  linkedTasks: RequirementLinkSummary[]
}

export interface RecordRequirementInput {
  idempotencyKey?: string
  title?: string
  requirementUrl?: string
  background?: string
  goal?: string
  acceptance?: string
  nextStep?: string
  relatedDocs?: string
  projectId?: number
  projectName?: string
  statusOptionId?: string
  localRef?: string | null
}

export interface UpdateRequirementInput {
  title?: string
  requirementUrl?: string
  background?: string
  goal?: string
  acceptance?: string
  nextStep?: string
  relatedDocs?: string
  statusOptionId?: string
  localRef?: string | null
}

export interface RecordRequirementResult {
  requirement: RequirementDetail
  created: boolean
}

export interface SearchRequirementsParams {
  q?: string
  projectId?: number
}