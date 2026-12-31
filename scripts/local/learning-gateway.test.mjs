import test from 'node:test'
import assert from 'node:assert/strict'
import { once } from 'node:events'
import {
  HttpError,
  MAGPIE_ENDPOINT,
  MAGPIE_MODEL,
  TRUSTED_ORIGIN,
  createGatewayServer,
  generateWithMagpie,
  parseMagpieAuthorization,
  parseModelResponse,
  startGateway,
  validateGenerateInput,
  verifyWorkbenchToken,
} from './learning-gateway.mjs'

const VALID_PLAN = JSON.stringify({
  title: '理解 HTTP 方法与状态码',
  summary: '用短练习建立请求方法与状态码的对应关系。',
  steps: [
    { title: '区分方法语义', action: '列出 GET 与 POST 的差异并各写一个请求。', acceptance: '能解释幂等与请求体。' },
    { title: '读状态码', action: '整理 2xx、4xx、5xx 的典型场景。', acceptance: '能给出三个正确例子。' },
    { title: '做一次验证', action: '用 curl 发送 GET/POST 并记录响应。', acceptance: '响应状态与预期一致。' },
  ],
})

function requestHeaders(overrides = {}) {
  return {
    'x-forwarded-proto': 'https',
    'x-forwarded-host': '127.0.0.1:18443',
    origin: TRUSTED_ORIGIN,
    authorization: 'Bearer test-token',
    ...overrides,
  }
}

async function withGateway(handler, run) {
  const server = createGatewayServer({
    authorization: 'Bearer test-secret',
    verifyToken: async () => {},
    generate: handler,
  })
  server.listen(0, '127.0.0.1')
  await once(server, 'listening')
  const { port } = server.address()
  try {
    await run(`http://127.0.0.1:${port}`)
  } finally {
    await new Promise((resolve) => server.close(resolve))
  }
}

test('根配置拒绝任意子路径与无 Bearer', () => {
  assert.equal(parseMagpieAuthorization('{"authorization":"Bearer test"}'), 'Bearer test')
  assert.throws(() => parseMagpieAuthorization('{"authorization":"Basic test"}'))
  assert.throws(() => parseMagpieAuthorization('{"authorization":"Bearer a\\nb"}'))
})

test('生成输入只接受白名单字段与合法长度', () => {
  assert.deepEqual(validateGenerateInput({ goal: '  学 HTTP  ', base: '  ', dailyMinutes: 20 }), {
    goal: '学 HTTP',
    base: null,
    dailyMinutes: 20,
  })
  assert.throws(() => validateGenerateInput({ goal: 'x', model: 'other' }), /不支持的字段/)
  assert.throws(() => validateGenerateInput({ goal: '   ' }), /请输入/)
  assert.throws(() => validateGenerateInput({ goal: 'x', dailyMinutes: 4 }), /每天学习时间/)
})

test('模型响应解析并保留用户输入与固定模型', () => {
  const result = parseModelResponse(
    JSON.stringify({ choices: [{ message: { content: '```json\n' + VALID_PLAN + '\n```' } }] }),
    { goal: '理解 HTTP', base: null, dailyMinutes: 20 },
  )
  assert.equal(result.model, MAGPIE_MODEL)
  assert.equal(result.totalSteps, 3)
  assert.equal(result.steps[0].done, false)
})

test('受信来源与鉴权校验先于调用模型', async () => {
  let called = 0
  await withGateway(async () => { called += 1; return {} }, async (base) => {
    const direct = await fetch(`${base}/api/learning-plans/status?x=1`, {
      headers: { authorization: 'Bearer test-token', referer: `${TRUSTED_ORIGIN}/learning` },
    })
    assert.equal(direct.status, 403)
    const wrongOrigin = await fetch(`${base}/api/learning-plans/status`, {
      headers: requestHeaders({ origin: 'https://evil.example' }),
    })
    assert.equal(wrongOrigin.status, 403)
    const missingAuth = await fetch(`${base}/api/learning-plans/status`, {
      headers: requestHeaders({ authorization: '' }),
    })
    assert.equal(missingAuth.status, 401)
    const badMethod = await fetch(`${base}/api/learning-plans/status`, {
      method: 'POST',
      headers: requestHeaders(),
    })
    assert.equal(badMethod.status, 405)
    assert.equal(called, 0)
  })
})

test('状态接口验证登录后返回固定模型', async () => {
  await withGateway(async () => { throw new Error('should not call model') }, async (base) => {
    const headers = requestHeaders({ referer: `${TRUSTED_ORIGIN}/learning` })
    delete headers.origin
    const response = await fetch(`${base}/api/learning-plans/status`, {
      headers,
    })
    assert.equal(response.status, 200)
    assert.equal(response.headers.get('x-pwb-local-learning'), '1')
    const payload = await response.json()
    assert.deepEqual(payload.data, { configured: true, model: MAGPIE_MODEL })
  })
})

test('生成接口校验鉴权、字段并向固定 Magpie 发送最小用户输入', async () => {
  let seen
  let verifyCalled = 0
  const server = createGatewayServer({
    authorization: 'Bearer test-secret',
    verifyToken: async (token) => {
      verifyCalled += 1
      assert.equal(token, 'test-token')
    },
    generate: async (input, authorization) => {
      seen = { input, authorization }
      return { id: null, title: 'HTTP 计划', steps: [] }
    },
  })
  server.listen(0, '127.0.0.1')
  await once(server, 'listening')
  try {
    const { port } = server.address()
    const base = `http://127.0.0.1:${port}`
    const response = await fetch(`${base}/api/learning-plans/generate`, {
      method: 'POST',
      headers: { ...requestHeaders(), 'content-type': 'application/json' },
      body: JSON.stringify({ goal: '理解 HTTP', base: '会 Java', dailyMinutes: 20 }),
    })
    assert.equal(response.status, 200)
    assert.equal(verifyCalled, 1)
    assert.deepEqual(seen.input, { goal: '理解 HTTP', base: '会 Java', dailyMinutes: 20 })
    assert.equal(seen.authorization, 'Bearer test-secret')
    const extra = await fetch(`${base}/api/learning-plans/generate`, {
      method: 'POST',
      headers: { ...requestHeaders(), 'content-type': 'application/json' },
      body: JSON.stringify({ goal: '理解 HTTP', model: 'other' }),
    })
    assert.equal(extra.status, 400)
  } finally {
    await new Promise((resolve) => server.close(resolve))
  }
})

test('未登录或校验服务不可用时拒绝生成', async () => {
  let called = 0
  const unauthorized = createGatewayServer({
    authorization: 'Bearer test-secret',
    verifyToken: async () => { throw new HttpError(401, '登录状态已失效，请重新登录') },
    generate: async () => { called += 1; return {} },
  })
  unauthorized.listen(0, '127.0.0.1')
  await once(unauthorized, 'listening')
  try {
    const base = `http://127.0.0.1:${unauthorized.address().port}`
    const response = await fetch(`${base}/api/learning-plans/status`, {
      headers: requestHeaders(),
    })
    assert.equal(response.status, 401)
    assert.equal(called, 0)
  } finally {
    await new Promise((resolve) => unauthorized.close(resolve))
  }
})

test('Magpie 请求固定端点、模型与 Bearer，不转发 Cookie', async () => {
  let seen
  const fakeFetch = async (url, options) => {
    seen = { url, options }
    return {
      status: 200,
      ok: true,
      text: async () => JSON.stringify({ choices: [{ message: { content: VALID_PLAN } }] }),
    }
  }
  const result = await generateWithMagpie(
    { goal: '理解 HTTP', base: null, dailyMinutes: 20 },
    'Bearer test-secret',
    fakeFetch,
  )
  assert.equal(seen.url, MAGPIE_ENDPOINT)
  const body = JSON.parse(seen.options.body)
  assert.equal(body.model, MAGPIE_MODEL)
  assert.equal(seen.options.headers.Authorization, 'Bearer test-secret')
  assert.equal(seen.options.headers.Cookie, undefined)
  assert.equal(result.model, MAGPIE_MODEL)
  assert.equal(result.totalSteps, 3)
})

test('云端登录校验 401 映射为未登录，网络失败映射为暂不可用', async () => {
  await assert.rejects(
    verifyWorkbenchToken('test-token', async () => ({ status: 401, ok: false })),
    (error) => error instanceof HttpError && error.status === 401,
  )
  await assert.rejects(
    verifyWorkbenchToken('test-token', async () => { throw new TypeError('offline') }),
    (error) => error instanceof HttpError && error.status === 503,
  )
})

test('Magpie 拒绝、断联与不可解析响应都保留输入并返回明确错误', async () => {
  const input = { goal: '理解 HTTP', base: null, dailyMinutes: 20 }
  await assert.rejects(
    generateWithMagpie(input, 'Bearer test-secret', async () => ({
      status: 401,
      ok: false,
      text: async () => '',
    })),
    (error) => error instanceof HttpError && error.status === 502 && error.message.includes('拒绝请求'),
  )
  await assert.rejects(
    generateWithMagpie(input, 'Bearer test-secret', async () => { throw new TypeError('offline') }),
    (error) => error instanceof HttpError && error.status === 503 && error.message.includes('无法连接'),
  )
  await assert.rejects(
    generateWithMagpie(input, 'Bearer test-secret', async () => ({
      status: 200,
      ok: true,
      text: async () => JSON.stringify({ choices: [{ message: { content: 'not json' } }] }),
    })),
    (error) => error instanceof HttpError && error.status === 502 && error.message.includes('无法解析'),
  )
})

test('startGateway 仅绑定回环且拒绝未知接口', async () => {
  const server = await startGateway({
    port: 0,
    authorization: 'Bearer test-secret',
    verifyToken: async () => {},
    generate: async () => ({}),
  })
  try {
    const address = server.address()
    assert.equal(address.address, '127.0.0.1')
    const response = await fetch(`http://127.0.0.1:${address.port}/api/projects`, {
      headers: requestHeaders(),
    })
    assert.equal(response.status, 404)
  } finally {
    await new Promise((resolve) => server.close(resolve))
  }
})
