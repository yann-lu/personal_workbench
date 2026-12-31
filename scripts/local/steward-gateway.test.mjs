import test from 'node:test'
import assert from 'node:assert/strict'
import { once } from 'node:events'
import { MAGPIE_ENDPOINT, MAGPIE_MODEL } from './learning-gateway.mjs'
import {
  CLOUD_MODEL_UNCONFIGURED_MESSAGE,
  TRUSTED_ORIGIN,
  createGatewayServer,
  createStewardService,
  isTrustedStewardRequest,
  parseStewardModelConfig,
  resolveDueDate,
  validateChatInput,
} from './steward-gateway.mjs'

function jsonResponse(status, payload) {
  return new Response(JSON.stringify(payload), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

function createMockBackend() {
  const state = {
    projects: [
      { id: 1, name: '会员中心（虚构）', archived: 0, color: 'green' },
      { id: 2, name: '消息中台（虚构）', archived: 0, color: 'blue' },
    ],
    fields: {
      1: [
        {
          id: 11,
          projectId: 1,
          name: 'status',
          isBuiltin: 1,
          optionsJson: [
            { id: 'o1', name: '待办', role: 'todo' },
            { id: 'o3', name: '已完成', role: 'done' },
          ],
        },
        { id: 12, projectId: 1, name: 'due_date', isBuiltin: 1, optionsJson: null },
      ],
      2: [
        {
          id: 21,
          projectId: 2,
          name: 'status',
          isBuiltin: 1,
          optionsJson: [
            { id: 'o1', name: '待办', role: 'todo' },
            { id: 'o3', name: '已完成', role: 'done' },
          ],
        },
        { id: 22, projectId: 2, name: 'due_date', isBuiltin: 1, optionsJson: null },
      ],
    },
    tasks: {
      1: [
        {
          id: 101,
          projectId: 1,
          parentId: null,
          title: '会员卡销售汇总口径统一（虚构）',
          updatedAt: '2026-12-31T09:00:00+08:00',
          values: { 11: 'o1', 12: '2026-12-31' },
        },
        {
          id: 102,
          projectId: 1,
          parentId: null,
          title: '整理字段说明（虚构）',
          updatedAt: '2026-12-30T09:00:00+08:00',
          values: { 11: 'o3', 12: '2026-12-30' },
        },
      ],
      2: [],
    },
    requirements: [
      {
        taskId: 101,
        projectId: 1,
        projectName: '会员中心（虚构）',
        title: '会员卡销售汇总口径统一（虚构）',
        nextStep: '核对优惠归属字段',
        statusOptionId: 'o1',
        statusName: '待办',
        updatedAt: '2026-12-31T09:00:00+08:00',
        background: '',
        goal: '',
        acceptance: '',
        relatedDocs: '',
        markdown: '',
        externalUrl: null,
        localRef: null,
        linkedIssues: [],
        linkedTasks: [],
      },
    ],
    issues: [
      {
        id: 201,
        title: '会员卡汇总缺少优惠金额（虚构）',
        symptom: '虚构症状',
        systemName: '示例系统',
        environment: '示例环境',
        impact: '',
        steps: '',
        rootCause: '',
        resolution: '',
        reviewAction: '核对汇总字段',
        status: 'investigating',
        taskId: 101,
        projectId: 1,
        localRef: null,
        occurredAt: '2026-12-30T10:00:00',
        occurrenceCount: 1,
        lastSeenAt: '2026-12-30T10:00:00',
        createdAt: '2026-12-30T10:00:00',
        updatedAt: '2026-12-31T09:10:00+08:00',
        timeline: [
          { id: 1, kind: 'created', content: '创建问题', createdAt: '2026-12-30T10:00:00' },
          { id: 2, kind: 'note', content: '已核对汇总口径，等待验证', createdAt: '2026-12-31T09:10:00' },
        ],
      },
      {
        id: 202,
        title: '退款汇总重复计数（虚构）',
        symptom: '虚构症状',
        systemName: '示例系统',
        environment: '示例环境',
        impact: '',
        steps: '',
        rootCause: '',
        resolution: '',
        reviewAction: '补充复核条件',
        status: 'review',
        taskId: null,
        projectId: null,
        localRef: null,
        occurredAt: '2026-12-30T11:00:00',
        occurrenceCount: 1,
        lastSeenAt: '2026-12-30T11:00:00',
        createdAt: '2026-12-30T11:00:00',
        updatedAt: '2026-12-31T08:00:00+08:00',
        timeline: [
          { id: 3, kind: 'created', content: '创建问题', createdAt: '2026-12-30T11:00:00' },
        ],
      },
      {
        id: 203,
        title: '已解决的示例问题',
        symptom: '',
        systemName: '示例系统',
        environment: '示例环境',
        impact: '',
        steps: '',
        rootCause: '',
        resolution: '',
        reviewAction: '',
        status: 'resolved',
        taskId: null,
        projectId: null,
        localRef: null,
        occurredAt: '2026-12-29T11:00:00',
        occurrenceCount: 1,
        lastSeenAt: '2026-12-29T11:00:00',
        createdAt: '2026-12-29T11:00:00',
        updatedAt: '2026-12-29T11:00:00',
        timeline: [],
      },
    ],
    standalone: [
      {
        id: 301,
        title: '整理周报（虚构）',
        scheduledDate: '2026-12-31',
        category: 'temp',
        completed: false,
        completedAt: null,
        group: 'today',
      },
    ],
    inbox: [],
    createdIssueKeys: new Map(),
    nextTaskId: 1000,
    nextIssueId: 2000,
    nextStandaloneId: 3000,
    calls: [],
    failOnce: new Map(),
  }

  function maybeFail(key) {
    if (state.failOnce.has(key)) {
      const count = state.failOnce.get(key)
      if (count > 0) {
        state.failOnce.set(key, count - 1)
        throw new Error(`injected failure: ${key}`)
      }
    }
  }

  async function apiFetch(url, options = {}) {
    const parsed = new URL(url)
    const method = options.method || 'GET'
    const path = parsed.pathname + parsed.search
    state.calls.push({ method, path })
    const body = options.body ? JSON.parse(options.body) : null
    const auth = options.headers?.Authorization
    if (auth !== 'Bearer test-token') return jsonResponse(401, { code: 401, message: 'unauthorized', data: null })
    if (path === '/api/auth/me') {
      return jsonResponse(200, { code: 0, message: 'ok', data: { id: 1, username: 'admin' } })
    }
    if (path === '/api/projects?archived=false') {
      return jsonResponse(200, { code: 0, message: 'ok', data: state.projects })
    }
    let match = /^\/api\/projects\/(\d+)\/fields$/.exec(parsed.pathname)
    if (match && method === 'GET') {
      return jsonResponse(200, { code: 0, message: 'ok', data: state.fields[Number(match[1])] || [] })
    }
    match = /^\/api\/projects\/(\d+)\/tasks$/.exec(parsed.pathname)
    if (match && method === 'GET') {
      return jsonResponse(200, { code: 0, message: 'ok', data: state.tasks[Number(match[1])] || [] })
    }
    if (match && method === 'POST') {
      maybeFail('task:create')
      const pid = Number(match[1])
      const task = {
        id: state.nextTaskId++,
        projectId: pid,
        parentId: body.parentId ?? null,
        title: body.title,
        updatedAt: '2026-12-31T10:00:00+08:00',
        values: { [state.fields[pid][0].id]: 'o1' },
      }
      state.tasks[pid].push(task)
      return jsonResponse(200, { code: 0, message: 'ok', data: task })
    }
    match = /^\/api\/tasks\/(\d+)\/fields\/(\d+)$/.exec(parsed.pathname)
    if (match && method === 'POST') {
      const tid = Number(match[1])
      const fid = Number(match[2])
      for (const tasks of Object.values(state.tasks)) {
        const task = tasks.find((item) => item.id === tid)
        if (task) {
          task.values[fid] = body.value
          return jsonResponse(200, { code: 0, message: 'ok', data: { fieldId: String(fid), value: body.value } })
        }
      }
      return jsonResponse(404, { code: 404, message: '任务不存在', data: null })
    }
    if (path.startsWith('/api/issues?') && method === 'GET') {
      const status = parsed.searchParams.get('status')
      const page = Number(parsed.searchParams.get('page') || '1')
      const size = Number(parsed.searchParams.get('size') || '100')
      let rows = state.issues.filter((item) => !status || item.status === status)
      const total = rows.length
      rows = rows.slice((page - 1) * size, page * size)
      return jsonResponse(200, {
        code: 0,
        message: 'ok',
        data: { records: rows.map(({ timeline, ...issue }) => issue), total, page, size },
      })
    }
    match = /^\/api\/issues\/(\d+)$/.exec(parsed.pathname)
    if (match && method === 'GET') {
      const issue = state.issues.find((item) => item.id === Number(match[1]))
      if (!issue) return jsonResponse(404, { code: 404, message: '问题不存在', data: null })
      const { timeline, ...publicIssue } = issue
      return jsonResponse(200, {
        code: 0,
        message: 'ok',
        data: { issue: publicIssue, timeline: timeline || [] },
      })
    }
    if (path === '/api/ai/issues/record' && method === 'POST') {
      maybeFail('issue:record')
      if (state.createdIssueKeys.has(body.idempotencyKey)) {
        const id = state.createdIssueKeys.get(body.idempotencyKey)
        const issue = state.issues.find((item) => item.id === id)
        const { timeline, ...publicIssue } = issue
        return jsonResponse(200, {
          code: 0,
          message: 'ok',
          data: { issue: { issue: publicIssue, timeline }, created: false },
        })
      }
      const projectId = body.taskId
        ? state.tasks[1].concat(state.tasks[2]).find((item) => item.id === body.taskId)?.projectId ?? null
        : null
      const issue = {
        id: state.nextIssueId++,
        title: body.title,
        symptom: body.symptom || '',
        systemName: null,
        environment: null,
        impact: '',
        steps: '',
        rootCause: '',
        resolution: '',
        reviewAction: '',
        status: body.status || 'investigating',
        taskId: body.taskId ?? null,
        projectId,
        localRef: null,
        occurredAt: '2026-12-31T10:00:00',
        occurrenceCount: 1,
        lastSeenAt: '2026-12-31T10:00:00',
        createdAt: '2026-12-31T10:00:00',
        updatedAt: '2026-12-31T10:00:00',
        timeline: [
          { id: state.nextIssueId, kind: 'note', content: body.timelineNote, createdAt: '2026-12-31T10:00:00' },
        ],
      }
      state.issues.push(issue)
      state.createdIssueKeys.set(body.idempotencyKey, issue.id)
      const { timeline, ...publicIssue } = issue
      return jsonResponse(200, {
        code: 0,
        message: 'ok',
        data: { issue: { issue: publicIssue, timeline }, created: true },
      })
    }
    match = /^\/api\/ai\/issues\/(\d+)\/update$/.exec(parsed.pathname)
    if (match && method === 'POST') {
      const issue = state.issues.find((item) => item.id === Number(match[1]))
      if (!issue) return jsonResponse(404, { code: 404, message: '问题不存在', data: null })
      if (body.timelineNote) {
        issue.timeline.push({
          id: 900 + issue.timeline.length,
          kind: 'note',
          content: body.timelineNote,
          createdAt: '2026-12-31T10:00:00',
        })
      }
      const { timeline, ...publicIssue } = issue
      return jsonResponse(200, {
        code: 0,
        message: 'ok',
        data: { issue: publicIssue, timeline },
      })
    }
    if (path.startsWith('/api/requirements?') && method === 'GET') {
      const projectId = parsed.searchParams.get('projectId')
      const q = parsed.searchParams.get('q') || ''
      const page = Number(parsed.searchParams.get('page') || '1')
      const size = Number(parsed.searchParams.get('size') || '100')
      let rows = state.requirements.filter((item) => !projectId || item.projectId === Number(projectId))
      if (q) rows = rows.filter((item) => item.title.includes(q))
      const total = rows.length
      rows = rows.slice((page - 1) * size, page * size)
      return jsonResponse(200, {
        code: 0,
        message: 'ok',
        data: { records: rows, total, page, size },
      })
    }
    match = /^\/api\/requirements\/(\d+)$/.exec(parsed.pathname)
    if (match && method === 'GET') {
      const row = state.requirements.find((item) => item.taskId === Number(match[1]))
      if (!row) return jsonResponse(404, { code: 404, message: '需求不存在', data: null })
      return jsonResponse(200, { code: 0, message: 'ok', data: row })
    }
    if (path === '/api/today' && method === 'GET') {
      const groups = ['overdue', 'today', 'upcoming', 'completed']
      const payload = {
        overdue: [],
        today: [],
        standaloneOverdue: [],
        standaloneToday: state.standalone.filter((item) => item.group === 'today'),
        standaloneUpcoming: state.standalone.filter((item) => item.group === 'upcoming'),
        standaloneCompleted: state.standalone.filter((item) => item.group === 'completed'),
        completedProject: [],
      }
      void groups
      return jsonResponse(200, { code: 0, message: 'ok', data: payload })
    }
    if (path === '/api/inbox' && method === 'GET') {
      return jsonResponse(200, { code: 0, message: 'ok', data: state.inbox })
    }
    if (path === '/api/inbox' && method === 'POST') {
      maybeFail('inbox:create')
      const item = {
        id: state.nextStandaloneId++,
        title: body.title,
        scheduledDate: null,
        category: null,
        completed: false,
        completedAt: null,
        group: 'unscheduled',
      }
      state.inbox.push(item)
      return jsonResponse(200, { code: 0, message: 'ok', data: item })
    }
    if (path === '/api/today/standalone' && method === 'POST') {
      maybeFail('standalone:create')
      const item = {
        id: state.nextStandaloneId++,
        title: body.title,
        scheduledDate: body.scheduledDate ?? null,
        category: body.category ?? null,
        completed: false,
        completedAt: null,
        group: body.scheduledDate === null ? 'unscheduled' : body.scheduledDate === '2026-12-31' ? 'today' : 'upcoming',
      }
      state.standalone.push(item)
      return jsonResponse(200, { code: 0, message: 'ok', data: item })
    }
    return jsonResponse(404, { code: 404, message: `not found: ${method} ${path}`, data: null })
  }

  function createFetch(planner) {
    return async (url, options = {}) => {
      if (url === MAGPIE_ENDPOINT) {
        const payload = JSON.parse(options.body)
        assert.equal(payload.model, MAGPIE_MODEL)
        assert.equal(payload.stream, false)
        assert.equal(options.headers.Authorization, 'Bearer test-secret')
        assert.equal(options.headers.Cookie, undefined)
        const userMessage = payload.messages[1].content
        const context = JSON.parse(userMessage)
        const plan = planner(context)
        return jsonResponse(200, {
          choices: [{ message: { content: JSON.stringify(plan) } }],
        })
      }
      return apiFetch(url, options)
    }
  }

  return { state, apiFetch, createFetch }
}

test('日期解析覆盖今天、明天、后天、指定日与未安排', () => {
  assert.equal(resolveDueDate('today', '2026-12-31'), '2026-12-31')
  assert.equal(resolveDueDate('tomorrow', '2026-12-31'), '2027-01-01')
  assert.equal(resolveDueDate('dayAfterTomorrow', '2026-12-30'), '2027-01-01')
  assert.equal(resolveDueDate('unscheduled', '2026-12-31'), null)
  assert.equal(resolveDueDate('', '2026-12-31'), '2026-12-31')
  assert.equal(resolveDueDate('2027-01-05', '2026-12-31'), '2027-01-05')
  assert.throws(() => resolveDueDate('2026-02-30', '2026-12-31'), /日期无效/)
  assert.throws(() => resolveDueDate('next-week', '2026-12-31'), /日期格式无效/)
})

test('聊天输入仅允许白名单字段与受限长度', () => {
  assert.deepEqual(
    validateChatInput({
      input: '  查未解决问题  ',
      scope: { projectId: null },
      previousResults: [{ kind: 'issue', id: 1 }],
      history: [{ role: 'user', text: '你好' }],
    }),
    {
      input: '查未解决问题',
      scope: { projectId: null },
      previousResults: [{ kind: 'issue', id: 1 }],
      history: [{ role: 'user', text: '你好' }],
      focusRecord: null,
      activeDraft: null,
      tracker: { version: 1, turn: 0, entities: [], lists: [] },
    },
  )
  assert.throws(() => validateChatInput({ input: 'x', scope: { projectId: null }, url: 'https://evil' }), /不支持的字段/)
  assert.throws(() => validateChatInput({ input: 'x', scope: { projectId: null, sql: 'select' } }), /不支持的字段/)
  assert.throws(() => validateChatInput({ input: 'x', scope: { projectId: 0 } }), /项目范围无效/)
  assert.throws(() => validateChatInput({ input: ' ', scope: { projectId: null } }), /请输入/)
  assert.throws(
    () => validateChatInput({ input: 'x', scope: { projectId: null }, focusRecord: { kind: 'issue', id: 1, token: 'x' } }),
    /不支持的字段/,
  )
})

test('受信来源检查拒绝直接访问、错误来源和跨站请求', async () => {
  const server = createGatewayServer({
    authorization: 'Bearer test-secret',
    verifyToken: async () => {},
    service: {
      async chat() { return { reply: 'ok' } },
      async confirm() { return {} },
    },
  })
  server.listen(0, '127.0.0.1')
  await once(server, 'listening')
  try {
    const base = `http://127.0.0.1:${server.address().port}`
    const headers = {
      Origin: TRUSTED_ORIGIN,
      Authorization: 'Bearer test-token',
      'Content-Type': 'application/json',
      'X-Forwarded-Proto': 'https',
      'X-Forwarded-Host': '127.0.0.1:18443',
    }
    const direct = await fetch(`${base}/api/steward/health`, {
      headers: { Origin: TRUSTED_ORIGIN, Authorization: 'Bearer test-token' },
    })
    assert.equal(direct.status, 403)
    const wrong = await fetch(`${base}/api/steward/health`, {
      headers: { ...headers, Origin: 'https://evil.example' },
    })
    assert.equal(wrong.status, 403)
    const same = await fetch(`${base}/api/steward/health`, { headers })
    assert.equal(same.status, 200)
    assert.equal(same.headers.get('access-control-allow-origin'), null)
    const missingAuth = await fetch(`${base}/api/steward/health`, {
      headers: { ...headers, Authorization: '' },
    })
    assert.equal(missingAuth.status, 401)
    const wrongMethod = await fetch(`${base}/api/steward/health`, {
      method: 'POST',
      headers,
    })
    assert.equal(wrongMethod.status, 405)
  } finally {
    await new Promise((resolve) => server.close(resolve))
  }
})

test('查询经过白名单 API，准确区分未解决方案与已解决记录', async () => {
  const backend = createMockBackend()
  const service = createStewardService({
    authorization: 'Bearer test-secret',
    fetchImpl: backend.createFetch((context) => {
      assert.equal(context.scope.kind, 'workspace')
      assert.equal(context.scope.includesStandalone, true)
      if (context.userInput.includes('已经解决')) {
        return { action: 'query', query: { kind: 'issues', status: 'resolved' } }
      }
      if (context.userInput.includes('不存在的词')) {
        return { action: 'query', query: { kind: 'requirements', keyword: '不存在的词' } }
      }
      return { action: 'query', query: { kind: 'issues', status: 'open' } }
    }),
    ledger: { get() { return null }, set() {}, remove() {} },
    now: () => Date.parse('2026-12-31T10:00:00+08:00'),
  })
  const open = await service.chat('test-token', {
    input: '查未解决问题',
    scope: { projectId: null },
  })
  assert.equal(open.mode, 'query')
  assert.equal(open.counts[0].value, 2)
  assert.deepEqual(open.cards.map((card) => card.id), [201, 202])
  assert.equal(open.cards[0].href, '/issues/201')
  assert.match(open.reply, /2 条/)
  assert.equal(backend.state.calls.every((call) => call.path.startsWith('/api/')), true)

  const resolved = await service.chat('test-token', {
    input: '已经解决的问题',
    scope: { projectId: null },
  })
  assert.equal(resolved.counts[0].value, 1)
  assert.equal(resolved.cards[0].id, 203)

  const empty = await service.chat('test-token', {
    input: '不存在的词',
    scope: { projectId: null },
  })
  assert.deepEqual(empty.cards, [])
  assert.equal(empty.counts[0].value, 0)
  assert.match(empty.reply, /没有找到/)
})

test('多轮指代读取时间线，并把“明天跟进”生成带关联和相对日期的待办草稿', async () => {
  const backend = createMockBackend()
  const seen = []
  const service = createStewardService({
    authorization: 'Bearer test-secret',
    fetchImpl: backend.createFetch((context) => {
      seen.push(context)
      if (context.userInput.includes('未解决')) {
        return { action: 'query', query: { kind: 'issues', status: 'open' } }
      }
      if (context.userInput.includes('第二个')) {
        return {
          action: 'timeline',
          reference: { kind: 'issue', ordinal: 2 },
        }
      }
      return {
        action: 'draft_todo',
        draft: {
          kind: 'todo',
          title: '跟进：退款汇总重复计数',
          independent: false,
          relatedKind: 'issue',
          relatedOrdinal: 1,
          dueDate: 'tomorrow',
          category: 'followup',
        },
      }
    }),
    ledger: { get() { return null }, set() {}, remove() {} },
    now: () => Date.parse('2026-12-31T10:00:00+08:00'),
  })
  await service.chat('test-token', {
    input: '查未解决问题',
    scope: { projectId: null },
  })
  const timeline = await service.chat('test-token', {
    input: '第二个进展到哪了',
    scope: { projectId: null },
    previousResults: [{ kind: 'issue', id: 201 }, { kind: 'issue', id: 202 }],
  })
  assert.equal(timeline.mode, 'timeline')
  assert.equal(timeline.cards[0].id, 202)
  assert.match(timeline.reply, /退款汇总重复计数/)
  assert.match(timeline.reply, /创建问题/)

  const drafted = await service.chat('test-token', {
    input: '明天跟进',
    scope: { projectId: null },
    previousResults: [{ kind: 'issue', id: 201 }],
  })
  assert.equal(drafted.mode, 'draft')
  assert.equal(drafted.draft.kind, 'todo')
  assert.equal(drafted.draft.dueDate, '2027-01-01')
  assert.equal(drafted.draft.category, 'followup')
  assert.deepEqual(drafted.draft.related, {
    kind: 'issue',
    id: 201,
    title: '会员卡汇总缺少优惠金额（虚构）',
    href: '/issues/201',
    projectId: 1,
    projectName: '会员中心（虚构）',
  })
  assert.equal(drafted.draft.projectId, 1)
  assert.equal(backend.state.tasks[1].length, 2)
  assert.equal(backend.state.issues.length, 3)
  const modelContext = seen.at(-1)
  assert.equal(modelContext.previousResults[0].title.length > 0, true)
  assert.equal(JSON.stringify(modelContext).includes('Bearer'), false)
})

test('显式确认才写入：项目待办与问题建立真实关联，重复提交不重复写', async () => {
  const backend = createMockBackend()
  let draftId = null
  const service = createStewardService({
    authorization: 'Bearer test-secret',
    fetchImpl: backend.createFetch((context) => {
      if (context.userInput === '准备待办') {
        return {
          action: 'draft_todo',
          draft: {
            kind: 'todo',
            title: '回归优惠汇总金额',
            relatedKind: 'issue',
            relatedId: 201,
            dueDate: 'tomorrow',
          },
        }
      }
      if (context.userInput === '准备问题') {
        return {
          action: 'draft_issue',
          draft: {
            kind: 'issue',
            title: '优惠汇总字段为空',
            details: '虚构验证信息',
            projectId: 1,
          },
        }
      }
      return { action: 'draft_todo', draft: { kind: 'todo', title: '独立测试待办', dueDate: 'unscheduled' } }
    }),
    ledger: (() => {
      const memory = new Map()
      return {
        get(key) { return memory.get(key) || null },
        set(key, value) { memory.set(key, JSON.parse(JSON.stringify(value))) },
        remove(key) { memory.delete(key) },
      }
    })(),
    now: () => Date.parse('2026-12-31T10:00:00+08:00'),
  })
  const draftResp = await service.chat('test-token', {
    input: '准备待办',
    scope: { projectId: 1 },
    focusRecord: { kind: 'issue', id: 201 },
  })
  draftId = draftResp.draft.draftId
  assert.equal(backend.state.tasks[1].length, 2, '草稿阶段不写任务')
  const beforeTimeline = backend.state.issues[0].timeline.length
  const confirm = await service.confirm('test-token', {
    draftId,
    scope: { projectId: 1 },
    draft: {
      kind: 'todo',
      title: '回归优惠汇总金额',
      details: null,
      projectId: 1,
      related: { kind: 'issue', id: 201 },
      dueDate: '2027-01-01',
      category: null,
    },
  })
  assert.equal(confirm.duplicate, false)
  assert.equal(confirm.record.kind, 'task')
  assert.equal(confirm.record.projectId, 1)
  assert.equal(backend.state.tasks[1].length, 3)
  const createdTask = backend.state.tasks[1][2]
  assert.equal(createdTask.parentId, 101)
  assert.equal(createdTask.values[12], '2027-01-01')
  assert.equal(backend.state.issues[0].timeline.length, beforeTimeline + 1)
  assert.match(backend.state.issues[0].timeline.at(-1).content, /新增跟进任务/)
  assert.deepEqual(confirm.links.map((link) => link.kind), ['issue', 'task'])

  const replay = await service.confirm('test-token', {
    draftId,
    scope: { projectId: 1 },
    draft: {
      kind: 'todo',
      title: '回归优惠汇总金额',
      details: null,
      projectId: 1,
      related: { kind: 'issue', id: 201 },
      dueDate: '2027-01-01',
      category: null,
    },
  })
  assert.equal(replay.duplicate, true)
  assert.equal(backend.state.tasks[1].length, 3)
  await assert.rejects(
    service.confirm('test-token', {
      draftId,
      scope: { projectId: 1 },
      draft: {
        kind: 'todo',
        title: '篡改后的待办',
        details: null,
        projectId: 1,
        related: { kind: 'issue', id: 201 },
        dueDate: '2027-01-01',
        category: null,
      },
    }),
    (error) => error.status === 409,
  )

  const issueDraft = await service.chat('test-token', {
    input: '准备问题',
    scope: { projectId: 1 },
  })
  assert.equal(backend.state.issues.length, 3)
  const issueConfirm = await service.confirm('test-token', {
    draftId: issueDraft.draft.draftId,
    scope: { projectId: 1 },
    draft: {
      kind: 'issue',
      title: '优惠汇总字段为空',
      details: '虚构验证信息',
      projectId: 1,
      related: null,
      dueDate: null,
      category: null,
    },
  })
  assert.equal(issueConfirm.record.kind, 'issue')
  assert.equal(backend.state.issues.length, 4)
  assert.equal(issueConfirm.links.some((link) => link.kind === 'task'), true)
  const issueReplay = await service.confirm('test-token', {
    draftId: issueDraft.draft.draftId,
    scope: { projectId: 1 },
    draft: {
      kind: 'issue',
      title: '优惠汇总字段为空',
      details: '虚构验证信息',
      projectId: 1,
      related: null,
      dueDate: null,
      category: null,
    },
  })
  assert.equal(issueReplay.duplicate, true)
  assert.equal(backend.state.issues.length, 4)

  const standaloneDraft = await service.chat('test-token', {
    input: '准备独立待办',
    scope: { projectId: null },
  })
  const standaloneConfirm = await service.confirm('test-token', {
    draftId: standaloneDraft.draft.draftId,
    scope: { projectId: null },
    draft: {
      kind: 'todo',
      title: '独立测试待办',
      details: null,
      projectId: null,
      related: null,
      dueDate: null,
      category: null,
    },
  })
  assert.equal(standaloneConfirm.record.kind, 'standalone')
  assert.equal(backend.state.inbox.length, 1)
})

test('部分写入失败后重试复用已创建任务，问题记录仍由服务端幂等键去重', async () => {
  const backend = createMockBackend()
  backend.state.failOnce.set('issue:record', 1)
  const service = createStewardService({
    authorization: 'Bearer test-secret',
    fetchImpl: backend.createFetch(() => ({
      action: 'draft_issue',
      draft: { kind: 'issue', title: '失败重试问题', projectId: 1 },
    })),
    ledger: (() => {
      const memory = new Map()
      return {
        get(key) { return memory.get(key) || null },
        set(key, value) { memory.set(key, JSON.parse(JSON.stringify(value))) },
        remove(key) { memory.delete(key) },
      }
    })(),
    now: () => Date.parse('2026-12-31T10:00:00+08:00'),
  })
  const drafted = await service.chat('test-token', {
    input: '记一个问题',
    scope: { projectId: 1 },
  })
  const request = {
    draftId: drafted.draft.draftId,
    scope: { projectId: 1 },
    draft: {
      kind: 'issue',
      title: '失败重试问题',
      details: null,
      projectId: 1,
      related: null,
      dueDate: null,
      category: null,
    },
  }
  await assert.rejects(service.confirm('test-token', request), /injected failure|暂时不可用|重试/)
  assert.equal(backend.state.tasks[1].length, 3)
  const retried = await service.confirm('test-token', request)
  assert.equal(retried.duplicate, false)
  assert.equal(backend.state.tasks[1].length, 3, '重试没有重复创建任务')
  assert.equal(backend.state.issues.length, 4)
  const replay = await service.confirm('test-token', request)
  assert.equal(replay.duplicate, true)
  assert.equal(backend.state.tasks[1].length, 3)
  assert.equal(backend.state.issues.length, 4)
})

test('项目范围阻止跨项目草稿，草稿仍等待显式确认', async () => {
  const backend = createMockBackend()
  const service = createStewardService({
    authorization: 'Bearer test-secret',
    fetchImpl: backend.createFetch(() => ({
      action: 'draft_todo',
      draft: { kind: 'todo', title: '错项目待办', projectId: 2, dueDate: 'today' },
    })),
    ledger: { get() { return null }, set() {}, remove() {} },
    now: () => Date.parse('2026-12-31T10:00:00+08:00'),
  })
  const result = await service.chat('test-token', {
    input: '记一个消息中台的待办',
    scope: { projectId: 1 },
  })
  assert.equal(result.mode, 'reply')
  assert.equal(result.draft, null)
  assert.match(result.reply, /不能把草稿写到其他项目/)
  assert.equal(backend.state.tasks[2].length, 0)
  assert.equal(backend.state.tasks[1].length, 2)
})

test('排查助手交接只返回站内链接，不写记录也不发送消息', async () => {
  const backend = createMockBackend()
  const service = createStewardService({
    authorization: 'Bearer test-secret',
    fetchImpl: backend.createFetch(() => ({
      action: 'handoff_tracebot',
      reference: { kind: 'issue', ordinal: 1 },
    })),
    ledger: { get() { return null }, set() {}, remove() {} },
    now: () => Date.parse('2026-12-31T10:00:00+08:00'),
  })
  const before = backend.state.calls.length
  const result = await service.chat('test-token', {
    input: '把这个问题交给排查助手',
    scope: { projectId: null },
    previousResults: [{ kind: 'issue', id: 201 }],
  })
  assert.equal(result.mode, 'handoff')
  assert.equal(result.handoff.issueId, 201)
  assert.equal(result.handoff.href, '/assistant?issue=201')
  assert.equal(backend.state.calls.length, before + 3)
  assert.equal(backend.state.tasks[1].length, 2)
})

test('项目序号与混合问法按项目 ID 限定统计，不串到整个工作台', async () => {
  const backend = createMockBackend()
  backend.state.projects.push({ id: 3, name: '第三项目（虚构）', archived: 0, color: 'amber' })
  backend.state.issues.push({
    ...backend.state.issues[0],
    id: 205,
    title: '消息中台未解决问题（虚构）',
    projectId: 2,
    timeline: [],
  })
  const contexts = []
  const service = createStewardService({
    authorization: 'Bearer test-secret',
    fetchImpl: backend.createFetch((context) => {
      contexts.push(context)
      return {
        action: 'query',
        query: { kind: 'overview', projectId: 2 },
      }
    }),
    ledger: { get() { return null }, set() {}, remove() {} },
    now: () => Date.parse('2026-12-31T10:00:00+08:00'),
  })
  const result = await service.chat('test-token', {
    input: '第二个项目有哪些需求和未解决问题？',
    scope: { projectId: null },
  })
  assert.equal(result.mode, 'query')
  assert.match(result.reply, /项目「消息中台（虚构）」/)
  assert.equal(result.counts.find((count) => count.label === '未解决问题').value, 1)
  assert.equal(result.counts.find((count) => count.label === '需求记录').value, 0)
  assert.equal(result.counts.some((count) => count.label === '今日独立任务'), false)
  assert.equal(result.cards.every((card) => card.projectId === 2), true)
  assert.deepEqual(
    contexts[0].projects.map((project) => [project.ordinal, project.id]),
    [[1, 1], [2, 2], [3, 3]],
  )
})

test('从原记录继续追问时把当前记录上下文交给模型并仍按范围校验', async () => {
  const backend = createMockBackend()
  let seenFocus = null
  const service = createStewardService({
    authorization: 'Bearer test-secret',
    fetchImpl: backend.createFetch((context) => {
      seenFocus = context.focusRecord
      return {
        action: 'timeline',
        reference: context.focusRecord
          ? { kind: context.focusRecord.kind, id: context.focusRecord.id }
          : null,
      }
    }),
    ledger: { get() { return null }, set() {}, remove() {} },
    now: () => Date.parse('2026-12-31T10:00:00+08:00'),
  })
  const result = await service.chat('test-token', {
    input: '它现在进展怎么样？',
    scope: { projectId: 1 },
    focusRecord: { kind: 'issue', id: 201 },
  })
  assert.equal(result.mode, 'timeline')
  assert.equal(result.cards[0].id, 201)
  assert.deepEqual(seenFocus, {
    kind: 'issue',
    id: 201,
    title: '会员卡汇总缺少优惠金额（虚构）',
    status: '排查中',
    href: '/issues/201',
  })

  seenFocus = null
  await assert.rejects(
    service.chat('test-token', {
      input: '它现在进展怎么样？',
      scope: { projectId: 1 },
      focusRecord: { kind: 'issue', id: 202 },
    }),
    /需要先指定一条记录/,
  )
  assert.equal(seenFocus, null)
})

test('本地按记录类型选择最近列表，不把问题序号套到需求上', async () => {
  const backend = createMockBackend()
  backend.state.requirements.push({
    ...backend.state.requirements[0],
    taskId: 102,
    title: '退款字段说明（虚构）',
    nextStep: '补充状态码说明',
  })
  const contexts = []
  let plannerCalls = 0
  const service = createStewardService({
    authorization: 'Bearer test-secret',
    fetchImpl: backend.createFetch((context) => {
      plannerCalls += 1
      contexts.push(context)
      if (context.userInput.includes('需求')) {
        return { action: 'query', query: { kind: 'requirements' } }
      }
      if (context.userInput.includes('未解决')) {
        return { action: 'query', query: { kind: 'issues', status: 'open' } }
      }
      return {
        action: 'timeline',
        reference: { kind: 'requirement', id: 101 },
      }
    }),
    ledger: { get() { return null }, set() {}, remove() {} },
    now: () => Date.parse('2026-12-31T10:00:00+08:00'),
  })
  const issues = await service.chat('test-token', {
    input: '有哪些未解决问题',
    scope: { projectId: null },
  })
  assert.deepEqual(issues.cards.map((card) => card.id), [201, 202])
  const callsBeforeMismatch = plannerCalls
  const mismatch = await service.chat('test-token', {
    input: '第二个需求现在什么状态',
    scope: { projectId: null },
    tracker: issues.tracker,
  })
  assert.equal(plannerCalls, callsBeforeMismatch, '跨类型无对应列表时由本地直接提示，不让模型猜')
  assert.equal(mismatch.mode, 'reply')
  assert.match(mismatch.reply, /没有需求记录/)

  const requirements = await service.chat('test-token', {
    input: '有哪些需求',
    scope: { projectId: null },
    tracker: issues.tracker,
  })
  assert.equal(requirements.cards.length, 2)
  const timeline = await service.chat('test-token', {
    input: '刚才第二个问题进展到哪了',
    scope: { projectId: null },
    tracker: requirements.tracker,
  })
  assert.equal(timeline.mode, 'timeline')
  assert.equal(timeline.cards[0].id, 202)
  assert.equal(timeline.focus.id, 202)
  const finalContext = contexts.at(-1)
  assert.equal(finalContext.resolvedReference.candidate.id, 202)
  assert.equal(finalContext.resolvedReference.listId, issues.tracker.lists.at(-1).listId)
  assert.equal(finalContext.tracker.lists.some((list) => list.kind === 'issue'), true)
  assert.equal(finalContext.tracker.lists.some((list) => list.kind === 'requirement'), true)
})

test('隔五轮以上交叉查询后仍能按类型恢复第二个问题的指代', async () => {
  const backend = createMockBackend()
  const service = createStewardService({
    authorization: 'Bearer test-secret',
    fetchImpl: backend.createFetch((context) => {
      const input = context.userInput
      if (input.includes('未解决')) {
        return { action: 'query', query: { kind: 'issues', status: 'open' } }
      }
      if (input.includes('需求')) {
        return { action: 'query', query: { kind: 'requirements' } }
      }
      if (input.includes('项目')) {
        return { action: 'query', query: { kind: 'projects' } }
      }
      if (input.includes('待办')) {
        return { action: 'query', query: { kind: 'tasks', window: 'all' } }
      }
      return { action: 'query', query: { kind: 'requirements' } }
    }),
    ledger: { get() { return null }, set() {}, remove() {} },
    now: () => Date.parse('2026-12-31T10:00:00+08:00'),
  })
  let tracker = undefined
  let result = await service.chat('test-token', {
    input: '查未解决问题',
    scope: { projectId: null },
    tracker,
  })
  tracker = result.tracker
  for (const query of ['有哪些需求', '今天有哪些待办', '有哪些项目', '再查需求', '全部待办', '再看需求']) {
    result = await service.chat('test-token', {
      input: query,
      scope: { projectId: null },
      tracker,
    })
    tracker = result.tracker
  }
  assert.ok(tracker.turn >= 7)
  assert.equal(tracker.lists.some((list) => list.kind === 'issue' && list.items[1]?.id === 202), true)
  const followup = await service.chat('test-token', {
    input: '刚才第二个问题进展到哪了',
    scope: { projectId: null },
    tracker,
  })
  assert.equal(followup.mode, 'timeline')
  assert.equal(followup.cards[0].id, 202)
  assert.match(followup.reply, /退款汇总重复计数/)
})

test('跨类型多候选不猜测，返回候选并可用序号继续选择', async () => {
  const backend = createMockBackend()
  let plannerCalls = 0
  const service = createStewardService({
    authorization: 'Bearer test-secret',
    fetchImpl: backend.createFetch(() => {
      plannerCalls += 1
      return { action: 'query', query: { kind: 'issues', status: 'open' } }
    }),
    ledger: { get() { return null }, set() {}, remove() {} },
    now: () => Date.parse('2026-12-31T10:00:00+08:00'),
  })
  const ambiguousTracker = {
    version: 1,
    turn: 4,
    entities: [
      { kind: 'issue', id: 201, title: '会员卡问题（虚构）', projectId: 1, projectName: '会员中心（虚构）', sourceTurn: 4 },
      { kind: 'requirement', id: 101, title: '会员卡需求（虚构）', projectId: 1, projectName: '会员中心（虚构）', sourceTurn: 4 },
    ],
    lists: [],
  }
  const ambiguous = await service.chat('test-token', {
    input: '它现在什么状态',
    scope: { projectId: 1 },
    tracker: ambiguousTracker,
  })
  assert.equal(plannerCalls, 0)
  assert.equal(ambiguous.mode, 'reply')
  assert.equal(ambiguous.candidates.length, 2)
  assert.match(ambiguous.reply, /可能指多条记录/)
  assert.equal(ambiguous.tracker.lists.at(-1).label, '待选择的候选记录')
  const chosen = await service.chat('test-token', {
    input: '第1个现在什么状态',
    scope: { projectId: 1 },
    tracker: ambiguous.tracker,
  })
  assert.equal(chosen.mode, 'timeline')
  assert.equal(chosen.cards[0].id, 201)
})

test('草稿关联“刚才第二个问题”使用本地目标并只更新该问题时间线', async () => {
  const backend = createMockBackend()
  const seen = []
  const service = createStewardService({
    authorization: 'Bearer test-secret',
    fetchImpl: backend.createFetch((context) => {
      seen.push(context)
      if (context.userInput.includes('未解决')) {
        return { action: 'query', query: { kind: 'issues', status: 'open' } }
      }
      return {
        action: 'draft_todo',
        draft: {
          kind: 'todo',
          title: '明天跟进测试退款汇总',
          relatedKind: 'issue',
          relatedId: 201,
          dueDate: 'tomorrow',
          category: 'followup',
        },
      }
    }),
    ledger: (() => {
      const memory = new Map()
      return {
        get(key) { return memory.get(key) || null },
        set(key, value) { memory.set(key, JSON.parse(JSON.stringify(value))) },
        remove(key) { memory.delete(key) },
      }
    })(),
    now: () => Date.parse('2026-12-31T10:00:00+08:00'),
  })
  const issues = await service.chat('test-token', {
    input: '查未解决问题',
    scope: { projectId: null },
  })
  const drafted = await service.chat('test-token', {
    input: '给刚才第二个问题记一个明天跟进测试的待办',
    scope: { projectId: null },
    tracker: issues.tracker,
  })
  assert.equal(drafted.mode, 'draft')
  assert.equal(seen.at(-1).resolvedReference.candidate.id, 202)
  assert.equal(drafted.draft.related.id, 202)
  assert.equal(drafted.draft.related.title, '退款汇总重复计数（虚构）')
  assert.equal(drafted.draft.dueDate, '2027-01-01')
  assert.equal(drafted.draft.related.projectId, null)

  const issue201Before = backend.state.issues.find((item) => item.id === 201).timeline.length
  const issue202Before = backend.state.issues.find((item) => item.id === 202).timeline.length
  const confirmed = await service.confirm('test-token', {
    draftId: drafted.draft.draftId,
    scope: { projectId: null },
    draft: {
      kind: drafted.draft.kind,
      title: drafted.draft.title,
      details: drafted.draft.details,
      projectId: drafted.draft.projectId,
      related: { kind: drafted.draft.related.kind, id: drafted.draft.related.id },
      dueDate: drafted.draft.dueDate,
      category: drafted.draft.category,
    },
  })
  assert.equal(confirmed.duplicate, false)
  assert.equal(backend.state.issues.find((item) => item.id === 201).timeline.length, issue201Before)
  assert.equal(backend.state.issues.find((item) => item.id === 202).timeline.length, issue202Before + 1)
})

test('模型引用的记录不在真实查询、关注或本地解析结果中时拒绝', async () => {
  const backend = createMockBackend()
  const service = createStewardService({
    authorization: 'Bearer test-secret',
    fetchImpl: backend.createFetch(() => ({
      action: 'handoff_tracebot',
      reference: { kind: 'issue', id: 201 },
    })),
    ledger: { get() { return null }, set() {}, remove() {} },
    now: () => Date.parse('2026-12-31T10:00:00+08:00'),
  })
  await assert.rejects(
    service.chat('test-token', {
      input: '把这个交给排查助手',
      scope: { projectId: null },
    }),
    (error) => error.status === 400 && /不在最近查询/.test(error.message),
  )
})

test('云端模型配置只接受固定聊天端点、HTTPS 或回环 HTTP 与合法模型名', () => {
  const local = parseStewardModelConfig('{"authorization":"Bearer local"}')
  assert.equal(local.authorization, 'Bearer local')
  assert.equal(local.endpoint, MAGPIE_ENDPOINT)
  assert.equal(local.model, MAGPIE_MODEL)

  const cloud = parseStewardModelConfig(JSON.stringify({
    authorization: 'Bearer cloud',
    endpoint: 'https://amr-link.open-design.ai/v1/chat/completions',
    model: 'deepseek-v4.1-flash-1214',
  }))
  assert.equal(cloud.endpoint, 'https://amr-link.open-design.ai/v1/chat/completions')
  assert.equal(cloud.model, 'deepseek-v4.1-flash-1214')

  for (const config of [
    { authorization: 'Bearer x', endpoint: 'http://amr-link.open-design.ai/v1/chat/completions' },
    { authorization: 'Bearer x', endpoint: 'https://amr-link.open-design.ai/v2/chat/completions' },
    { authorization: 'Bearer x', endpoint: 'https://user:pass@amr-link.open-design.ai/v1/chat/completions' },
    { authorization: 'Bearer x', endpoint: 'https://amr-link.open-design.ai/v1/chat/completions?url=evil' },
    { authorization: 'Bearer x', model: 'bad model name' },
    { authorization: 'Basic x' },
  ]) {
    assert.throws(() => parseStewardModelConfig(JSON.stringify(config)))
  }
})

test('受信 HTTP 云端入口严格匹配转发协议、主机、来源与登录', async () => {
  const trustedOrigin = 'http://101.34.207.232'
  const server = createGatewayServer({
    authorization: 'Bearer test-secret',
    trustedOrigin,
    mode: 'cloud-steward',
    endpoint: 'https://amr-link.open-design.ai/v1/chat/completions',
    model: 'deepseek-v4.1-flash-1214',
    verifyToken: async () => {},
    service: {
      async chat() { return { reply: 'ok' } },
      async confirm() { return {} },
    },
  })
  server.listen(0, '127.0.0.1')
  await once(server, 'listening')
  try {
    const base = `http://127.0.0.1:${server.address().port}`
    const headers = {
      Origin: trustedOrigin,
      Authorization: 'Bearer test-token',
      'X-Forwarded-Proto': 'http',
      'X-Forwarded-Host': '101.34.207.232',
    }
    const valid = await fetch(`${base}/api/steward/health`, { headers })
    assert.equal(valid.status, 200)
    const body = await valid.json()
    assert.equal(body.data.ready, true)
    assert.equal(body.data.configured, true)
    assert.equal(body.data.mode, 'cloud-steward')
    assert.equal(body.data.model, 'deepseek-v4.1-flash-1214')

    assert.equal((await fetch(`${base}/api/steward/health`, {
      headers: { ...headers, 'X-Forwarded-Proto': 'https' },
    })).status, 403)
    assert.equal((await fetch(`${base}/api/steward/health`, {
      headers: { ...headers, Origin: 'https://127.0.0.1:18443' },
    })).status, 403)
    assert.equal((await fetch(`${base}/api/steward/health`, {
      headers: { ...headers, Authorization: '' },
    })).status, 401)
  } finally {
    await new Promise((resolve) => server.close(resolve))
  }
})

test('云端未配置模型时健康接口返回明确横幅状态且聊天不调用模型', async () => {
  const server = createGatewayServer({
    trustedOrigin: 'http://101.34.207.232',
    mode: 'cloud-steward',
    allowUnconfigured: true,
    verifyToken: async () => {},
  })
  server.listen(0, '127.0.0.1')
  await once(server, 'listening')
  try {
    const base = `http://127.0.0.1:${server.address().port}`
    const headers = {
      Origin: 'http://101.34.207.232',
      Authorization: 'Bearer test-token',
      'X-Forwarded-Proto': 'http',
      'X-Forwarded-Host': '101.34.207.232',
      'Content-Type': 'application/json',
    }
    const health = await fetch(`${base}/api/steward/health`, { headers })
    assert.equal(health.status, 200)
    const payload = await health.json()
    assert.equal(payload.data.ready, false)
    assert.equal(payload.data.configured, false)
    assert.equal(payload.data.message, CLOUD_MODEL_UNCONFIGURED_MESSAGE)

    const chat = await fetch(`${base}/api/steward/chat`, {
      method: 'POST',
      headers,
      body: JSON.stringify({ input: '查项目', scope: { projectId: null } }),
    })
    assert.equal(chat.status, 503)
    assert.equal((await chat.json()).message, CLOUD_MODEL_UNCONFIGURED_MESSAGE)
  } finally {
    await new Promise((resolve) => server.close(resolve))
  }
})

test('云端管家使用配置的上游端点与模型，不向模型转发 Cookie', async () => {
  const backend = createMockBackend()
  const endpoint = 'https://amr-link.open-design.ai/v1/chat/completions'
  const model = 'deepseek-v4.1-flash-1214'
  let seen = null
  const service = createStewardService({
    authorization: 'Bearer cloud-secret',
    endpoint,
    model,
    fetchImpl: async (url, options = {}) => {
      if (url === endpoint) {
        seen = { url, options, payload: JSON.parse(options.body) }
        return jsonResponse(200, {
          choices: [{ message: { content: JSON.stringify({ action: 'query', query: { kind: 'projects' } }) } }],
        })
      }
      return backend.apiFetch(url, options)
    },
    ledger: { get() { return null }, set() {}, remove() {} },
    now: () => Date.parse('2026-12-31T10:00:00+08:00'),
  })
  const result = await service.chat('test-token', {
    input: '有哪些项目',
    scope: { projectId: null },
  })
  assert.equal(result.mode, 'query')
  assert.equal(seen.url, endpoint)
  assert.equal(seen.payload.model, model)
  assert.equal(seen.options.headers.Authorization, 'Bearer cloud-secret')
  assert.equal(seen.options.headers.Cookie, undefined)
  assert.equal(JSON.stringify(seen.payload).includes('test-token'), false)
})
