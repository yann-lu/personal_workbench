#!/usr/bin/env node
import { McpServer } from '@modelcontextprotocol/sdk/server/mcp.js'
import { StdioServerTransport } from '@modelcontextprotocol/sdk/server/stdio.js'
import { WorkbenchClient } from '@personalworkbench/client'
import { z } from 'zod'

const baseUrl = process.env.WORKBENCH_BASE_URL ?? 'http://127.0.0.1:8080'
const token = process.env.WORKBENCH_API_TOKEN
if (!token) {
  console.error('缺少环境变量 WORKBENCH_API_TOKEN（使用 workbench-cli token create 发放）')
  process.exit(1)
}

const client = new WorkbenchClient({ baseUrl, token })
const server = new McpServer({ name: 'personal-workbench', version: '1.0.0' })

const recordSchema = {
  idempotencyKey: z.string().min(1).max(64),
  title: z.string().min(1).max(128),
  occurredAt: z.string().optional(),
  systemName: z.string().max(128).optional(),
  environment: z.string().max(64).optional(),
  symptom: z.string().optional(),
  impact: z.string().optional(),
  steps: z.string().optional(),
  rootCause: z.string().optional(),
  resolution: z.string().optional(),
  reviewAction: z.string().optional(),
  status: z.enum(['investigating', 'resolved', 'review']).optional(),
  taskId: z.number().int().positive().optional(),
  localRef: z.string().uuid().optional(),
  timelineNote: z.string().optional(),
}

server.tool(
  'record_issue',
  '幂等记录线上问题；重复 idempotencyKey 返回已有记录。勿写入令牌、客户数据或完整日志。',
  recordSchema,
  async (args) => {
    const result = await client.recordIssue(args)
    const summary = {
      id: result.issue.issue.id,
      created: result.created,
      title: result.issue.issue.title,
      status: result.issue.issue.status,
      occurrenceCount: result.issue.issue.occurrenceCount,
    }
    return { content: [{ type: 'text', text: JSON.stringify(summary, null, 2) }] }
  },
)

server.tool(
  'update_issue',
  '更新问题字段并追加时间线；可 recordOccurrence 标记再次发生。',
  {
    issueId: z.number().int().positive(),
    title: z.string().max(128).optional(),
    status: z.enum(['investigating', 'resolved', 'review']).optional(),
    appendSteps: z.string().optional(),
    timelineNote: z.string().optional(),
    recordOccurrence: z.boolean().optional(),
    rootCause: z.string().optional(),
    resolution: z.string().optional(),
    reviewAction: z.string().optional(),
    taskId: z.number().int().positive().optional(),
  },
  async ({ issueId, ...patch }) => {
    const detail = await client.updateIssue(issueId, patch)
    const summary = {
      id: detail.issue.id,
      status: detail.issue.status,
      occurrenceCount: detail.issue.occurrenceCount,
      lastSeenAt: detail.issue.lastSeenAt,
      timelineEntries: detail.timeline.length,
    }
    return { content: [{ type: 'text', text: JSON.stringify(summary, null, 2) }] }
  },
)

server.tool(
  'search_issues',
  '按关键词、系统、状态、日期或关联任务搜索问题。',
  {
    q: z.string().optional(),
    systemName: z.string().optional(),
    status: z.enum(['investigating', 'resolved', 'review']).optional(),
    from: z.string().optional(),
    to: z.string().optional(),
    taskId: z.number().int().positive().optional(),
  },
  async (params) => {
    const rows = await client.searchIssues(params)
    const summary = rows.map((row) => ({
      id: row.issue.id,
      title: row.issue.title,
      status: row.issue.status,
      systemName: row.issue.systemName,
      occurrenceCount: row.issue.occurrenceCount,
    }))
    return { content: [{ type: 'text', text: JSON.stringify(summary, null, 2) }] }
  },
)

server.tool(
  'get_issue',
  '获取问题详情与时间线。',
  { issueId: z.number().int().positive() },
  async ({ issueId }) => {
    const detail = await client.getIssue(issueId)
    return { content: [{ type: 'text', text: JSON.stringify(detail, null, 2) }] }
  },
)

const requirementRecordSchema = {
  idempotencyKey: z.string().max(64).optional(),
  title: z.string().max(128).optional(),
  requirementUrl: z.string().max(512).optional(),
  background: z.string().optional(),
  goal: z.string().optional(),
  acceptance: z.string().optional(),
  nextStep: z.string().max(512).optional(),
  relatedDocs: z.string().optional(),
  projectId: z.number().int().positive().optional(),
  projectName: z.string().max(128).optional(),
  statusOptionId: z.string().max(64).optional(),
  localRef: z.string().uuid().optional(),
}

server.tool(
  'record_requirement',
  '幂等记录需求任务（复用现有 task）；保存公司需求链接为外部入口，不抓取页面。需 idempotencyKey 或 requirementUrl。',
  requirementRecordSchema,
  async (args) => {
    const result = await client.recordRequirement(args)
    const summary = {
      taskId: result.requirement.taskId,
      created: result.created,
      title: result.requirement.title,
      projectId: result.requirement.projectId,
      requirementUrl: result.requirement.requirementUrl,
    }
    return { content: [{ type: 'text', text: JSON.stringify(summary, null, 2) }] }
  },
)

server.tool(
  'update_requirement',
  '更新需求内容与任务状态（statusOptionId 为项目状态选项 id）。',
  {
    taskId: z.number().int().positive(),
    title: z.string().max(128).optional(),
    requirementUrl: z.string().max(512).optional(),
    background: z.string().optional(),
    goal: z.string().optional(),
    acceptance: z.string().optional(),
    nextStep: z.string().max(512).optional(),
    relatedDocs: z.string().optional(),
    statusOptionId: z.string().max(64).optional(),
    localRef: z.string().uuid().optional(),
  },
  async ({ taskId, ...patch }) => {
    const detail = await client.updateRequirement(taskId, patch)
    return {
      content: [{
        type: 'text',
        text: JSON.stringify({
          taskId: detail.taskId,
          title: detail.title,
          statusName: detail.statusName,
          nextStep: detail.nextStep,
        }, null, 2),
      }],
    }
  },
)

server.tool(
  'search_requirements',
  '按关键词或项目搜索需求任务。',
  {
    q: z.string().optional(),
    projectId: z.number().int().positive().optional(),
  },
  async (params) => {
    const rows = await client.searchRequirements(params)
    const summary = rows.map((row) => ({
      taskId: row.taskId,
      title: row.title,
      projectName: row.projectName,
      statusName: row.statusName,
      requirementUrl: row.requirementUrl,
    }))
    return { content: [{ type: 'text', text: JSON.stringify(summary, null, 2) }] }
  },
)

server.tool(
  'get_requirement',
  '获取需求结构化详情与关联问题/子任务。',
  { taskId: z.number().int().positive() },
  async ({ taskId }) => {
    const detail = await client.getRequirement(taskId)
    return { content: [{ type: 'text', text: JSON.stringify(detail, null, 2) }] }
  },
)

server.tool(
  'list_projects',
  '列出可归属的项目（解析 projectId / projectName 时使用）。',
  {},
  async () => {
    const rows = await client.listProjects()
    return { content: [{ type: 'text', text: JSON.stringify(rows, null, 2) }] }
  },
)

const transport = new StdioServerTransport()
await server.connect(transport)