import { getData, http, postData, putData } from '@/shared/lib/http'
import type { ApiEnvelope, PageData } from '@/shared/types'

export interface Requirement {
  taskId: number
  projectId: number
  projectName: string | null
  title: string
  nextStep: string | null
  externalUrl: string | null
  localRef: string | null
  statusOptionId: string | null
  statusName: string | null
  updatedAt: string
}

export interface RequirementInput {
  projectId: number
  title: string
  background: string
  goal: string
  acceptance: string
  nextStep: string
  relatedDocs: string
  externalUrl: string
  localRef: string | null
  statusOptionId?: string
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
  markdown: string
  localRef: string | null
  statusOptionId: string | null
  statusName: string | null
  updatedAt: string
  linkedIssues: { id: number; title: string; context: string | null }[]
  linkedTasks: { id: number; title: string; context: string | null }[]
}

export interface IssueTimelineEntry {
  id: number
  kind: string
  content: string
  createdAt: string
}

export interface Issue {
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
  status: 'investigating' | 'resolved' | 'review'
  taskId: number | null
  projectId: number | null
  localRef: string | null
  occurrenceCount: number
  lastSeenAt: string | null
  updatedAt: string
}

export interface IssueDetail {
  issue: Issue
  timeline: IssueTimelineEntry[]
}

export type IssueInput = Omit<Issue, 'id' | 'projectId' | 'updatedAt' | 'occurrenceCount' | 'lastSeenAt'>

export interface ResourceLink {
  id: number
  name: string
  url: string
  description: string | null
  category: string | null
  tags: string | null
  projectId: number | null
  updatedAt: string
}

export type ResourceInput = Omit<ResourceLink, 'id' | 'updatedAt'>

export interface CloudHit {
  source: 'project' | 'task' | 'requirement' | 'issue' | 'resource'
  id: number
  title: string
  context: string | null
  excerpt: string
  updatedAt: string
  projectId: number | null
}

export interface TraceBotConfig {
  entryUrl: string | null
  configured: boolean
  updatedAt: string | null
}

export interface TraceBotPreview {
  summary: string
  redactions: string[]
  redacted: boolean
}

export interface TraceBotRecord {
  id: number
  issueId: number
  idempotencyKey: string
  summary: string
  conclusion: string
  sessionRef: string | null
  statusBefore: string | null
  statusAfter: string | null
  createdAt: string
}

export interface TraceBotBackfillInput {
  idempotencyKey: string
  summary: string
  conclusion: string
  sessionRef: string
  status: 'investigating' | 'review' | 'resolved'
  rootCause: string
  reviewAction: string
  confirmed: boolean
}

export interface TraceBotBackfillResult {
  issue: IssueDetail
  record: TraceBotRecord
  duplicate: boolean
}

export interface LearningStep {
  id: number
  title: string
  done: boolean
}

export interface LearningTrack {
  id: number
  name: string
  summary: string | null
  taskId: number
  projectId: number
  projectName: string
  taskTitle: string
  localRef: string | null
  nextStep: string | null
  derivedNextStep: string | null
  completedSteps: number
  totalSteps: number
  steps: LearningStep[]
  updatedAt: string
}

export interface LearningTrackInput {
  name: string
  summary: string
  taskId: number
  localRef: string | null
  nextStep: string
}

export interface LearningPlanStep {
  id: number | null
  title: string
  action: string
  acceptance: string
  done: boolean
  completedAt: string | null
}

export interface LearningPlan {
  id: number | null
  title: string
  goal: string
  summary: string | null
  base: string | null
  dailyMinutes: number | null
  model: string | null
  completedSteps: number
  totalSteps: number
  steps: LearningPlanStep[]
  createdAt: string | null
  updatedAt: string | null
}

export interface LearningPlanInput {
  title: string
  goal: string
  summary: string
  base: string
  dailyMinutes: number | null
  model: string | null
  steps: Array<{ title: string; action: string; acceptance: string }>
}

export interface LearningPlanStatus {
  configured: boolean
  model: string
}

export const workbenchApi = {
  requirements: () => getData<Requirement[]>('/api/requirements'),
  requirementsPage: (params: Record<string, unknown> & { page: number; size: number }) =>
    getData<PageData<Requirement>>('/api/requirements', params),
  requirementDetail: (taskId: number) => getData<RequirementDetail>(`/api/requirements/${taskId}`),
  createRequirement: (data: RequirementInput) => postData<Requirement>('/api/requirements', data),
  updateRequirementFull: (taskId: number, data: RequirementInput) =>
    putData<Requirement>(`/api/requirements/${taskId}`, data),
  issues: (params?: Record<string, unknown>) => getData<Issue[]>('/api/issues', params),
  issuesPage: (params: Record<string, unknown> & { page: number; size: number }) =>
    getData<PageData<Issue>>('/api/issues', params),
  issue: (id: number) => getData<IssueDetail>(`/api/issues/${id}`),
  createIssue: (data: IssueInput) => postData<Issue>('/api/issues', data),
  updateIssue: (id: number, data: IssueInput) => putData<Issue>(`/api/issues/${id}`, data),
  deleteIssue: (id: number) => postData<void>(`/api/issues/${id}/delete`),
  resources: () => getData<ResourceLink[]>('/api/resources'),
  createResource: (data: ResourceInput) => postData<ResourceLink>('/api/resources', data),
  updateResource: (id: number, data: ResourceInput) => putData<ResourceLink>(`/api/resources/${id}`, data),
  deleteResource: (id: number) => postData<void>(`/api/resources/${id}/delete`),
  search: (q: string) => getData<CloudHit[]>('/api/search', { q }),
  traceBotConfig: () => getData<TraceBotConfig>('/api/tracebot/config'),
  saveTraceBotConfig: (entryUrl: string) =>
    putData<TraceBotConfig>('/api/tracebot/config', { entryUrl }),
  traceBotPreview: (issueId: number) =>
    getData<TraceBotPreview>(`/api/issues/${issueId}/tracebot-preview`),
  backfillTraceBot: (issueId: number, data: TraceBotBackfillInput) =>
    postData<TraceBotBackfillResult>(`/api/issues/${issueId}/tracebot/backfill`, data),
  traceBotRecords: (issueId: number) =>
    getData<TraceBotRecord[]>(`/api/issues/${issueId}/tracebot/records`),
  learningTracks: () => getData<LearningTrack[]>('/api/learning-tracks'),
  createLearningTrack: (data: LearningTrackInput) =>
    postData<LearningTrack>('/api/learning-tracks', data),
  updateLearningTrack: (id: number, data: LearningTrackInput) =>
    putData<LearningTrack>(`/api/learning-tracks/${id}`, data),
  deleteLearningTrack: (id: number) =>
    postData<void>(`/api/learning-tracks/${id}/delete`),
  learningPlans: () => getData<LearningPlan[]>('/api/learning-plans'),
  learningPlan: (id: number) => getData<LearningPlan>(`/api/learning-plans/${id}`),
  learningPlanStatus: () => getData<LearningPlanStatus>('/api/learning-plans/status'),
  generateLearningPlan: async (data: { goal: string; base?: string; dailyMinutes?: number | null }) => {
    const response = await http.post<ApiEnvelope<LearningPlan>>(
      '/api/learning-plans/generate',
      data,
      { timeout: 75000 },
    )
    return response.data.data
  },
  saveLearningPlan: (data: LearningPlanInput) =>
    postData<LearningPlan>('/api/learning-plans', data),
  deleteLearningPlan: (id: number) =>
    postData<void>(`/api/learning-plans/${id}/delete`),
  completeLearningStep: (planId: number, stepId: number) =>
    postData<LearningPlan>(`/api/learning-plans/${planId}/steps/${stepId}/complete`),
  reopenLearningStep: (planId: number, stepId: number) =>
    postData<LearningPlan>(`/api/learning-plans/${planId}/steps/${stepId}/reopen`),
}
