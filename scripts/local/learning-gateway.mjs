#!/usr/bin/env node

import fs from 'node:fs'
import http from 'node:http'
import os from 'node:os'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

export const TRUSTED_ORIGIN = 'https://127.0.0.1:18443'
export const MAGPIE_ENDPOINT = 'http://127.0.0.1:3425/v1/chat/completions'
export const MAGPIE_MODEL = 'opendesign/deepseek-v4.1-flash-1214'
export const AUTH_ME_URL = 'http://127.0.0.1:19080/api/auth/me'
export const DEFAULT_PORT = 19443
export const DEFAULT_CONFIG_PATH = path.join(
  os.homedir(),
  'Library/Application Support/Personal Workbench Local/magpie.json',
)

const MAX_BODY_BYTES = 16 * 1024
const MAGPIE_TIMEOUT_MS = 60_000
const AUTH_TIMEOUT_MS = 5_000
const SYSTEM_PROMPT = `你是个人学习规划助手。只输出一个严格 JSON 对象，不要 Markdown 代码块或额外说明。
JSON 格式：
{"title":"简短计划标题","summary":"一句话说明","steps":[{"title":"步骤标题","action":"具体做什么","acceptance":"如何验收"}]}
要求：
1. 只依据本次提供的学习目标、基础和每日时间；不假设未提供的个人背景，不编造链接或资料。
2. 生成 3 到 5 个有先后顺序、可在一个学习周期内推进的步骤。
3. 每一步的 action 要具体可执行，acceptance 要能通过产出或行为判断是否完成。
4. 总共不超过 900 字，语言与用户输入一致。`

export class HttpError extends Error {
  constructor(status, message) {
    super(message)
    this.status = status
  }
}

function sendJson(res, status, payload, headers = {}) {
  if (res.writableEnded) return
  const body = JSON.stringify(payload)
  res.statusCode = status
  res.setHeader('Content-Type', 'application/json; charset=utf-8')
  res.setHeader('Cache-Control', 'no-store')
  res.setHeader('X-Content-Type-Options', 'nosniff')
  res.setHeader('X-PWB-Local-Learning', '1')
  for (const [key, value] of Object.entries(headers)) res.setHeader(key, value)
  res.end(body)
}

function sendData(res, data) {
  sendJson(res, 200, { code: 0, message: 'ok', data })
}

function sendError(res, status, message) {
  sendJson(res, status, { code: status, message, data: null })
}

function isLoopback(address) {
  return address === '127.0.0.1' || address === '::1' || address === '::ffff:127.0.0.1'
}

export function isTrustedForwardedRequest(req) {
  if (!isLoopback(req.socket?.remoteAddress || '')) return false
  if (req.headers['x-forwarded-proto'] !== 'https') return false
  const forwardedHost = req.headers['x-forwarded-host'] || req.headers.host
  if (forwardedHost !== '127.0.0.1:18443') return false
  const secFetchSite = req.headers['sec-fetch-site']
  if (secFetchSite && secFetchSite !== 'same-origin') return false
  const origin = req.headers.origin
  if (origin !== undefined) return origin === TRUSTED_ORIGIN
  const referer = req.headers.referer
  return typeof referer === 'string' && referer.startsWith(`${TRUSTED_ORIGIN}/`)
}

function extractBearer(req) {
  const header = req.headers.authorization
  if (typeof header !== 'string' || !header.startsWith('Bearer ')) return null
  const token = header.slice(7).trim()
  if (!token || token.length > 4096 || /[\s\r\n]/.test(token)) return null
  return token
}

export async function verifyWorkbenchToken(token, fetchImpl = fetch) {
  const controller = new AbortController()
  const timer = setTimeout(() => controller.abort(), AUTH_TIMEOUT_MS)
  try {
    const response = await fetchImpl(AUTH_ME_URL, {
      headers: {
        Authorization: `Bearer ${token}`,
        Accept: 'application/json',
      },
      redirect: 'error',
      signal: controller.signal,
    })
    if (response.status === 401 || response.status === 403) {
      throw new HttpError(401, '登录状态已失效，请重新登录')
    }
    if (!response.ok) {
      throw new HttpError(503, '暂时无法验证工作台登录状态，请稍后重试')
    }
    let payload = null
    try {
      payload = await response.json()
    } catch {
      throw new HttpError(503, '暂时无法验证工作台登录状态，请稍后重试')
    }
    if (!payload || payload.code !== 0) {
      throw new HttpError(503, '暂时无法验证工作台登录状态，请稍后重试')
    }
  } catch (error) {
    if (error instanceof HttpError) throw error
    throw new HttpError(503, '暂时无法验证工作台登录状态，请稍后重试')
  } finally {
    clearTimeout(timer)
  }
}

export function parseMagpieAuthorization(contents) {
  let parsed
  try {
    parsed = JSON.parse(contents)
  } catch {
    throw new Error('Magpie 私有配置不是有效 JSON')
  }
  const authorization = parsed?.authorization
  if (
    typeof authorization !== 'string'
    || !authorization.startsWith('Bearer ')
    || authorization.length > 4096
    || /[\r\n]/.test(authorization)
    || !authorization.slice(7).trim()
  ) {
    throw new Error('Magpie 私有配置缺少 Bearer 认证')
  }
  return authorization
}

export function loadMagpieAuthorization(configPath = DEFAULT_CONFIG_PATH) {
  const stat = fs.statSync(configPath)
  if (!stat.isFile()) throw new Error('Magpie 私有配置不是普通文件')
  if ((stat.mode & 0o077) !== 0) {
    throw new Error('Magpie 私有配置文件权限必须仅允许当前用户读写')
  }
  return parseMagpieAuthorization(fs.readFileSync(configPath, 'utf8'))
}

export function validateGenerateInput(value) {
  if (!value || typeof value !== 'object' || Array.isArray(value)) {
    throw new HttpError(400, '请求内容无效')
  }
  const allowed = new Set(['goal', 'base', 'dailyMinutes'])
  if (Object.keys(value).some((key) => !allowed.has(key))) {
    throw new HttpError(400, '请求包含不支持的字段')
  }
  if (typeof value.goal !== 'string') throw new HttpError(400, '请输入想学的目标')
  const goal = value.goal.trim()
  if (!goal) throw new HttpError(400, '请输入想学的目标')
  if (goal.length > 1000) throw new HttpError(400, '学习目标不能超过 1000 字符')

  let base = null
  if (value.base !== undefined && value.base !== null) {
    if (typeof value.base !== 'string') throw new HttpError(400, '当前基础格式无效')
    base = value.base.trim()
    if (base.length > 300) throw new HttpError(400, '当前基础不能超过 300 字符')
    if (!base) base = null
  }

  let dailyMinutes = null
  if (value.dailyMinutes !== undefined && value.dailyMinutes !== null) {
    if (!Number.isInteger(value.dailyMinutes) || value.dailyMinutes < 5 || value.dailyMinutes > 240) {
      throw new HttpError(400, '每天学习时间应为 5 到 240 分钟')
    }
    dailyMinutes = value.dailyMinutes
  }
  return { goal, base, dailyMinutes }
}

function userContent(input) {
  let content = `学习目标：${input.goal}`
  if (input.base) content += `\n当前基础：${input.base}`
  if (input.dailyMinutes !== null) content += `\n每天可学习时间：${input.dailyMinutes} 分钟`
  return content
}

function requiredText(value, max, label) {
  if (typeof value !== 'string') throw new HttpError(502, `模型返回缺少${label}`)
  const trimmed = value.trim()
  if (!trimmed || trimmed.length > max) throw new HttpError(502, `模型返回的${label}无效`)
  return trimmed
}

function optionalText(value, max) {
  if (typeof value !== 'string') return null
  const trimmed = value.trim()
  if (!trimmed) return null
  if (trimmed.length > max) throw new HttpError(502, '模型返回的摘要过长')
  return trimmed
}

export function parseModelResponse(rawBody, input) {
  let root
  let content
  try {
    root = JSON.parse(rawBody)
    content = root?.choices?.[0]?.message?.content
  } catch {
    throw new HttpError(502, '模型返回的内容无法解析为学习计划，请重新生成或直接手动建计划；你的输入已保留')
  }
  if (typeof content !== 'string' || !content.trim()) {
    throw new HttpError(502, '模型返回的内容无法解析为学习计划，请重新生成或直接手动建计划；你的输入已保留')
  }
  let text = content.trim()
  if (text.startsWith('```')) {
    const firstBreak = text.indexOf('\n')
    const lastFence = text.lastIndexOf('```')
    if (firstBreak >= 0 && lastFence > firstBreak) text = text.slice(firstBreak + 1, lastFence).trim()
  }
  const start = text.indexOf('{')
  const end = text.lastIndexOf('}')
  if (start < 0 || end <= start) {
    throw new HttpError(502, '模型返回的内容无法解析为学习计划，请重新生成或直接手动建计划；你的输入已保留')
  }
  let plan
  try {
    plan = JSON.parse(text.slice(start, end + 1))
  } catch {
    throw new HttpError(502, '模型返回的内容无法解析为学习计划，请重新生成或直接手动建计划；你的输入已保留')
  }
  const title = requiredText(plan?.title, 120, '计划标题')
  const summary = optionalText(plan?.summary, 500)
  if (!Array.isArray(plan?.steps) || plan.steps.length < 3 || plan.steps.length > 6) {
    throw new HttpError(502, '模型返回的内容无法解析为学习计划，请重新生成或直接手动建计划；你的输入已保留')
  }
  const steps = plan.steps.map((step) => ({
    id: null,
    title: requiredText(step?.title, 120, '步骤标题'),
    action: requiredText(step?.action, 1000, '步骤动作'),
    acceptance: requiredText(step?.acceptance, 600, '步骤验收标准'),
    done: false,
    completedAt: null,
  }))
  return {
    id: null,
    title,
    goal: input.goal,
    summary,
    base: input.base,
    dailyMinutes: input.dailyMinutes,
    model: MAGPIE_MODEL,
    completedSteps: 0,
    totalSteps: steps.length,
    steps,
    createdAt: null,
    updatedAt: null,
  }
}

export async function generateWithMagpie(input, authorization, fetchImpl = fetch) {
  const payload = {
    model: MAGPIE_MODEL,
    stream: false,
    temperature: 0.35,
    max_tokens: 1400,
    messages: [
      { role: 'system', content: SYSTEM_PROMPT },
      { role: 'user', content: userContent(input) },
    ],
  }
  const controller = new AbortController()
  const timer = setTimeout(() => controller.abort(), MAGPIE_TIMEOUT_MS)
  let response
  let raw
  try {
    response = await fetchImpl(MAGPIE_ENDPOINT, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
        Authorization: authorization,
      },
      body: JSON.stringify(payload),
      redirect: 'error',
      signal: controller.signal,
    })
    raw = await response.text()
  } catch (error) {
    if (controller.signal.aborted) {
      throw new HttpError(504, '本机模型生成超时，请重试或直接手动建计划；你的输入已保留')
    }
    if (error instanceof TypeError) {
      throw new HttpError(503, '无法连接本机学习模型网关，请确认本机模型服务已启动；你的输入已保留')
    }
    throw new HttpError(503, '本机学习模型网关暂时不可用，请稍后重试或直接手动建计划；你的输入已保留')
  } finally {
    clearTimeout(timer)
  }
  if (response.status === 401 || response.status === 403) {
    throw new HttpError(
      502,
      `本机学习模型网关拒绝请求（HTTP ${response.status}），请检查本机模型权限；你的输入已保留`,
    )
  }
  if (!response.ok) {
    throw new HttpError(
      502,
      `本机学习模型网关返回错误（HTTP ${response.status}），请稍后重试或手动建计划；你的输入已保留`,
    )
  }
  return parseModelResponse(raw, input)
}

function readJsonBody(req) {
  return new Promise((resolve, reject) => {
    const type = req.headers['content-type'] || ''
    if (!String(type).toLowerCase().startsWith('application/json')) {
      reject(new HttpError(415, '请求内容类型必须为 application/json'))
      return
    }
    const declared = Number(req.headers['content-length'])
    if (Number.isFinite(declared) && declared > MAX_BODY_BYTES) {
      reject(new HttpError(413, '请求内容过大'))
      return
    }
    let total = 0
    const chunks = []
    req.on('data', (chunk) => {
      total += chunk.length
      if (total > MAX_BODY_BYTES) {
        reject(new HttpError(413, '请求内容过大'))
        req.destroy()
        return
      }
      chunks.push(chunk)
    })
    req.on('end', () => {
      try {
        const text = Buffer.concat(chunks).toString('utf8')
        resolve(JSON.parse(text))
      } catch {
        reject(new HttpError(400, '请求内容不是有效 JSON'))
      }
    })
    req.on('error', () => reject(new HttpError(400, '请求读取失败')))
  })
}

export function createGatewayServer({
  authorization,
  verifyToken = verifyWorkbenchToken,
  generate = generateWithMagpie,
} = {}) {
  if (typeof authorization !== 'string' || !authorization.startsWith('Bearer ')) {
    throw new Error('缺少 Magpie Bearer 认证')
  }
  return http.createServer(async (req, res) => {
    try {
      if (!isTrustedForwardedRequest(req)) {
        sendError(res, 403, '仅允许受信本机入口访问学习网关')
        return
      }
      let pathname
      try {
        pathname = new URL(req.url || '/', TRUSTED_ORIGIN).pathname
      } catch {
        sendError(res, 400, '请求地址无效')
        return
      }
      if (pathname === '/api/learning-plans/status') {
        if (req.method !== 'GET') {
          sendJson(res, 405, { code: 405, message: '请求方法不支持', data: null }, { Allow: 'GET' })
          return
        }
        const token = extractBearer(req)
        if (!token) {
          sendError(res, 401, '缺少登录凭证')
          return
        }
        await verifyToken(token)
        sendData(res, { configured: true, model: MAGPIE_MODEL })
        return
      }
      if (pathname === '/api/learning-plans/generate') {
        if (req.method !== 'POST') {
          sendJson(
            res,
            405,
            { code: 405, message: '请求方法不支持', data: null },
            { Allow: 'POST' },
          )
          return
        }
        const token = extractBearer(req)
        if (!token) {
          sendError(res, 401, '缺少登录凭证')
          return
        }
        await verifyToken(token)
        const body = await readJsonBody(req)
        const input = validateGenerateInput(body)
        const data = await generate(input, authorization)
        sendData(res, data)
        return
      }
      sendError(res, 404, '接口不存在')
    } catch (error) {
      if (error instanceof HttpError) {
        sendError(res, error.status, error.message)
        return
      }
      console.error(`[pwb-learning] unexpected error: ${error?.name || 'Error'}`)
      sendError(res, 500, '本机学习网关暂时不可用，请稍后重试')
    }
  })
}

export function startGateway(options) {
  const port = options.port ?? DEFAULT_PORT
  const host = options.host ?? '127.0.0.1'
  const server = createGatewayServer(options)
  return new Promise((resolve, reject) => {
    server.once('error', reject)
    server.listen(port, host, () => resolve(server))
  })
}

async function main() {
  const configPath = process.env.PWB_LOCAL_LEARNING_CONFIG || DEFAULT_CONFIG_PATH
  const port = Number(process.env.PWB_LOCAL_LEARNING_PORT || DEFAULT_PORT)
  const authorization = loadMagpieAuthorization(configPath)
  const server = await startGateway({ port, authorization })
  const address = server.address()
  const actualPort = typeof address === 'object' && address ? address.port : port
  console.log(`[pwb-learning] listening on http://127.0.0.1:${actualPort}`)
  const stop = () => server.close(() => process.exit(0))
  process.on('SIGTERM', stop)
  process.on('SIGINT', stop)
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  main().catch((error) => {
    const message = String(error?.message || 'unknown').replace(/Bearer\s+\S+/gi, 'Bearer <redacted>')
    console.error(`[pwb-learning] startup failed: ${message}`)
    process.exit(1)
  })
}
