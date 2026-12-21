#!/usr/bin/env node
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { Client } from '@modelcontextprotocol/sdk/client/index.js'
import { StdioClientTransport } from '@modelcontextprotocol/sdk/client/stdio.js'

const __dirname = path.dirname(fileURLToPath(import.meta.url))
const mcpEntry = path.join(__dirname, 'dist/index.js')

const baseUrl = process.env.WORKBENCH_BASE_URL ?? 'http://127.0.0.1:19080'

function parseToolText(result) {
  const text = result?.content?.find((c) => c.type === 'text')?.text
  if (!text) throw new Error('tool result missing text')
  return JSON.parse(text)
}

async function api(method, urlPath, body, token) {
  const headers = { Accept: 'application/json' }
  if (token) headers.Authorization = `Bearer ${token}`
  if (body) headers['Content-Type'] = 'application/json'
  const res = await fetch(`${baseUrl}${urlPath}`, { method, headers, body: body ? JSON.stringify(body) : undefined })
  const json = await res.json().catch(() => ({}))
  return { status: res.status, json }
}

async function withMcp(token, fn) {
  const transport = new StdioClientTransport({
    command: 'node',
    args: [mcpEntry],
    env: { ...process.env, WORKBENCH_BASE_URL: baseUrl, WORKBENCH_API_TOKEN: token },
  })
  const client = new Client({ name: 'verify-ai-channel', version: '1.0.0' })
  await client.connect(transport)
  try {
    return await fn(client)
  } finally {
    await transport.close()
  }
}

async function main() {
  const report = { ok: [], fail: [] }
  const pass = (name) => {
    report.ok.push(name)
    console.log(`PASS ${name}`)
  }
  const fail = (name, err) => {
    report.fail.push(`${name}: ${err}`)
    console.error(`FAIL ${name}: ${err}`)
  }

  const login = await api('POST', '/api/auth/login', { username: 'admin', password: 'admin123' })
  const jwt = login.json?.data?.token
  if (!jwt) {
    console.error('login failed', login)
    process.exit(1)
  }

  let taskId
  const proj = await api('GET', '/api/projects', null, jwt)
  let projects = proj.json?.data
  if (!Array.isArray(projects) || !projects.length) {
    const seeded = await api('POST', '/api/projects', { name: 'MCP验收项目' }, jwt)
    if (seeded.json?.data) projects = [seeded.json.data]
  }
  if (Array.isArray(projects) && projects.length) {
    const pid = projects[0].id
    const created = await api('POST', `/api/projects/${pid}/tasks`, { title: 'MCP验收关联任务' }, jwt)
    taskId = created.json?.data?.id
  }
  if (taskId) pass(`seed_task_id=${taskId}`)
  else fail('seed_task', 'no project/task')

  const tok = await api('POST', '/api/ai/tokens', { name: 'mcp-accept' }, jwt)
  const token = tok.json?.data?.token
  if (!token) {
    fail('create_token', JSON.stringify(tok.json))
    process.exit(1)
  }
  pass('create_token')

  await withMcp(token, async (client) => {
    const tools = await client.listTools()
    const names = tools.tools.map((t) => t.name).sort()
    const expected = [
      'get_issue',
      'get_requirement',
      'list_projects',
      'record_issue',
      'record_requirement',
      'search_issues',
      'search_requirements',
      'update_issue',
      'update_requirement',
    ]
    if (JSON.stringify(names) === JSON.stringify(expected)) pass('mcp/tools/list')
    else fail('mcp/tools/list', names.join(','))

    let projectId = projects?.[0]?.id
    if (!projectId) {
      const listed = parseToolText(await client.callTool({ name: 'list_projects', arguments: {} }))
      if (Array.isArray(listed) && listed.length) projectId = listed[0].id
    }
    const reqKey = `req-accept-${Date.now()}`
    const reqUrl = `http://corp.example/require/${Date.now()}`
    const rq1 = parseToolText(
      await client.callTool({
        name: 'record_requirement',
        arguments: {
          idempotencyKey: reqKey,
          title: 'MCP验收需求',
          requirementUrl: reqUrl,
          projectId,
          background: '背景',
          nextStep: '下一步',
        },
      }),
    )
    if (rq1.created && rq1.taskId) pass('mcp/record_requirement')
    else fail('mcp/record_requirement', JSON.stringify(rq1))

    const rq2 = parseToolText(
      await client.callTool({
        name: 'record_requirement',
        arguments: {
          idempotencyKey: reqKey,
          title: 'MCP验收需求',
          requirementUrl: reqUrl,
          projectId,
          background: '背景',
        },
      }),
    )
    if (!rq2.created && rq2.taskId === rq1.taskId) pass('mcp/requirement_idempotent')
    else fail('mcp/requirement_idempotent', JSON.stringify(rq2))

    const reqDetail = parseToolText(
      await client.callTool({ name: 'get_requirement', arguments: { taskId: rq1.taskId } }),
    )
    if (reqDetail.requirementUrl === reqUrl && reqDetail.title === 'MCP验收需求') pass('mcp/get_requirement/url')
    else fail('mcp/get_requirement/url', JSON.stringify(reqDetail))

  const linked = parseToolText(
      await client.callTool({
        name: 'record_issue',
        arguments: {
          idempotencyKey: `issue-for-req-${reqKey}`,
          title: '关联需求的问题',
          systemName: 'accept-system',
          taskId: rq1.taskId,
        },
      }),
    )
  if (linked.created || linked.id) pass('mcp/issue_link_requirement_task')

    const rqSearch = parseToolText(
      await client.callTool({ name: 'search_requirements', arguments: { q: 'MCP验收' } }),
    )
    if (Array.isArray(rqSearch) && rqSearch.some((r) => r.taskId === rq1.taskId)) pass('mcp/search_requirements')
    else fail('mcp/search_requirements', JSON.stringify(rqSearch))

    const key = `accept-${Date.now()}`
    const r1 = parseToolText(
      await client.callTool({
        name: 'record_issue',
        arguments: {
          idempotencyKey: key,
          title: 'MCP验收问题',
          systemName: 'accept-system',
          taskId,
          timelineNote: 'MCP 首次',
        },
      }),
    )
    if (r1.created && r1.id) pass('mcp/record_issue')
    else fail('mcp/record_issue', JSON.stringify(r1))

    const r2 = parseToolText(
      await client.callTool({
        name: 'record_issue',
        arguments: { idempotencyKey: key, title: '不同标题应忽略', systemName: 'other' },
      }),
    )
    if (!r2.created && r2.id === r1.id) pass('mcp/idempotent_retry')
    else fail('mcp/idempotent_retry', JSON.stringify(r2))

    const detailAfterIdem = parseToolText(
      await client.callTool({ name: 'get_issue', arguments: { issueId: r1.id } }),
    )
    if (detailAfterIdem.issue.title === 'MCP验收问题' && detailAfterIdem.issue.systemName === 'accept-system') {
      pass('mcp/idempotent_no_overwrite')
    } else {
      fail('mcp/idempotent_no_overwrite', JSON.stringify(detailAfterIdem.issue))
    }

    const other = parseToolText(
      await client.callTool({
        name: 'record_issue',
        arguments: { idempotencyKey: `${key}-other`, title: 'MCP第二条', systemName: 'accept-system' },
      }),
    )
    if (other.created && other.id !== r1.id) pass('mcp/distinct_keys')
    else fail('mcp/distinct_keys', JSON.stringify(other))

    const r3 = parseToolText(
      await client.callTool({
        name: 'update_issue',
        arguments: {
          issueId: r1.id,
          status: 'review',
          timelineNote: '状态推进',
          recordOccurrence: true,
          appendSteps: 'MCP 追加步骤',
        },
      }),
    )
    if (r3.occurrenceCount >= 2 && r3.status === 'review') pass('mcp/update_issue')
    else fail('mcp/update_issue', JSON.stringify(r3))

    const search = parseToolText(
      await client.callTool({ name: 'search_issues', arguments: { q: 'MCP验收', taskId } }),
    )
    if (Array.isArray(search) && search.some((row) => row.id === r1.id)) pass('mcp/search_issues')
    else fail('mcp/search_issues', JSON.stringify(search))

    const detail = parseToolText(
      await client.callTool({ name: 'get_issue', arguments: { issueId: r1.id } }),
    )
    if (detail.issue.taskId === taskId) pass('mcp/get_issue/task')
    else fail('mcp/get_issue/task', String(detail.issue.taskId))
    if (detail.timeline.length >= 3) pass('mcp/get_issue/timeline')
    else fail('mcp/get_issue/timeline', `len=${detail.timeline.length}`)
  })

  const revokeTok = await api('POST', '/api/ai/tokens', { name: 'revoke-mcp' }, jwt)
  const revokeToken = revokeTok.json?.data?.token
  const revokeId = revokeTok.json?.data?.id
  const beforeRevoke = await api('GET', '/api/ai/issues/search?q=x', null, revokeToken)
  await api('POST', `/api/ai/tokens/${revokeId}/revoke`, null, jwt)
  const afterRevoke = await api('GET', '/api/ai/issues/search?q=x', null, revokeToken)
  let mcpRevokeFailed = false
  await withMcp(revokeToken, async (client) => {
    const tool = await client.callTool({ name: 'search_issues', arguments: { q: 'x' } })
    if (tool.isError) mcpRevokeFailed = true
  }).catch(() => {
    mcpRevokeFailed = true
  })
  if (beforeRevoke.status === 200 && afterRevoke.status === 401 && mcpRevokeFailed) pass('mcp/revoked_token')
  else {
    fail('mcp/revoked_token', `before=${beforeRevoke.status} after=${afterRevoke.status} mcpErr=${mcpRevokeFailed}`)
  }

  console.log(JSON.stringify(report, null, 2))
  process.exit(report.fail.length ? 1 : 0)
}

main().catch((err) => {
  console.error(err)
  process.exit(1)
})