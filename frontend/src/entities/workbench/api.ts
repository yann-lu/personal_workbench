import { getData, postData, putData } from '@/shared/lib/http'
import type { PageData } from '@/shared/types'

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
  source: 'project' | 'task' | 'issue' | 'resource'
  id: number
  title: string
  context: string | null
  excerpt: string
  updatedAt: string
  projectId: number | null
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
}
