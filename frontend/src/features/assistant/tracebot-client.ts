import { resolveAssistantApiBase, resolveAssistantRequestBase } from './local-entry'
import { assertAssistantEventStream, parseAssistantJsonEnvelope } from './assistant-response'

export {
  ASSISTANT_LOCAL_ENTRY_KEY,
  DEFAULT_LOCAL_ASSISTANT_URL,
  LOOPBACK_ASSISTANT_PROXY_PATH,
  assistantFallbackBase,
  assistantDisplayUrl,
  clearAssistantLocalEntry,
  isLoopbackAssistantPage,
  normalizeAssistantRootEntry,
  readAssistantLocalEntry,
  resolveAssistantApiBase,
  resolveAssistantRequestBase,
  saveAssistantLocalEntry,
  shouldFallbackToDefaultAssistant,
} from './local-entry'

export interface TraceBotSession {
  sessionId: string
  title?: string | null
  preview?: string | null
  status?: string | null
  createdAt?: string | null
  agentId?: string | null
  workspaceId?: string | null
}

export interface TraceBotModel {
  channelCode?: string
  displayName?: string
  providerCode?: string
  modelCode?: string
  enabled?: boolean
  active?: boolean
}

export interface TraceBotSkill {
  name: string
  description?: string
  enabled?: boolean
}

export interface TraceBotMcpServer {
  name: string
  transport?: string
}

export interface TraceBotEffectiveConfig {
  extensions?: {
    mcp?: {
      enabled?: boolean | string | number
      servers?: Record<string, unknown>
    }
    skills?: {
      enabled?: boolean | string | number
    }
  }
  agent?: {
    tools?: {
      allowed?: string
      deny?: string
    }
    'default-cwd'?: string
  }
}

export interface AssistantImage {
  dataUrl: string
  mimeType?: string
  name?: string
  sizeBytes?: number
}

export interface AssistantMessageItem {
  id: string
  role: 'user' | 'assistant' | 'tool'
  content: string
  reasoning?: string
  streaming?: boolean
  status?: string
  error?: string
  images?: AssistantImage[]
  toolName?: string
  callId?: string
  args?: unknown
  result?: unknown
  toolStatus?: string
  durationMs?: number | null
  occurredAt?: string | null
}

export interface AssistantStreamRequest {
  agentId: string
  message: string
  cwd?: string
  approvalMode?: string
  images?: string[]
}

export interface AssistantStreamEvent {
  type: string
  data: Record<string, unknown>
}

export class AssistantHttpError extends Error {
  status: number

  constructor(status: number, message: string) {
    super(message)
    this.name = 'AssistantHttpError'
    this.status = status
  }
}

let itemSequence = 0

export function newAssistantItemId(prefix = 'msg'): string {
  itemSequence += 1
  return `${prefix}-${Date.now()}-${itemSequence}`
}

export function assistantApiBase(): string {
  return resolveAssistantApiBase()
}

function buildUrl(path: string, baseOverride?: string): string {
  if (path.startsWith('/__tracebot') || /^https?:\/\//i.test(path)) return path
  return `${resolveAssistantRequestBase(baseOverride)}${path.startsWith('/') ? path : `/${path}`}`
}

function asRecord(value: unknown): Record<string, unknown> | null {
  return value && typeof value === 'object' && !Array.isArray(value)
    ? (value as Record<string, unknown>)
    : null
}

function asString(value: unknown): string {
  return typeof value === 'string' ? value : ''
}

async function requestJson<T>(
  path: string,
  options: RequestInit & { timeoutMs?: number; baseOverride?: string } = {},
): Promise<T> {
  const { timeoutMs = 8000, signal, baseOverride, ...init } = options
  const controller = new AbortController()
  const timer = window.setTimeout(() => controller.abort(), timeoutMs)
  const forwardAbort = () => controller.abort()
  if (signal) {
    if (signal.aborted) controller.abort()
    else signal.addEventListener('abort', forwardAbort, { once: true })
  }
  try {
    let response: Response
    try {
      const headers = new Headers(init.headers)
      headers.set('Accept', 'application/json')
      if (init.body) headers.set('Content-Type', 'application/json')
      response = await fetch(buildUrl(path, baseOverride), {
        ...init,
        signal: controller.signal,
        headers,
      })
    } catch (error) {
      if (controller.signal.aborted) {
        throw new Error(signal?.aborted ? '请求已取消' : '连接本机排查助手超时')
      }
      throw new Error(
        error instanceof TypeError
          ? '无法连接本机排查助手，请确认本机服务已启动'
          : '本机排查助手连接失败',
      )
    }
    const text = await response.text()
    const contentType = response.headers.get('content-type')
    if (!response.ok) {
      let payload: Record<string, unknown> | null = null
      try {
        if (contentType?.toLowerCase().includes('json') && text) {
          payload = JSON.parse(text) as Record<string, unknown>
        }
      } catch {
        payload = null
      }
      const message =
        asString(payload?.info)
        || asString(payload?.message)
        || asString(payload?.error)
        || `本机排查助手返回 HTTP ${response.status}`
      throw new AssistantHttpError(response.status, message)
    }
    const payload = parseAssistantJsonEnvelope(contentType, text)
    if (payload.code !== '00000') {
      throw new Error(asString(payload.info) || `本机排查助手返回业务错误 ${String(payload.code)}`)
    }
    return payload.data as T
  } finally {
    window.clearTimeout(timer)
    if (signal) signal.removeEventListener('abort', forwardAbort)
  }
}

export function getEffectiveConfig(
  signal?: AbortSignal,
  baseOverride?: string,
): Promise<TraceBotEffectiveConfig> {
  return requestJson<TraceBotEffectiveConfig | null>('/api/harness/config/effective', {
    signal,
    baseOverride,
  }).then((config) => {
    if (!config || typeof config !== 'object' || Array.isArray(config)) {
      throw new Error('本机排查助手返回的有效配置为空，请检查服务状态后重试')
    }
    return config as TraceBotEffectiveConfig
  })
}

export function getModels(signal?: AbortSignal): Promise<TraceBotModel[]> {
  return requestJson<TraceBotModel[]>('/api/harness/settings/models', { signal })
}

export function getSkills(signal?: AbortSignal): Promise<TraceBotSkill[]> {
  return requestJson<TraceBotSkill[]>('/api/harness/extensions/skills', { signal })
}

export function getMcpServers(signal?: AbortSignal): Promise<TraceBotMcpServer[]> {
  return requestJson<TraceBotMcpServer[]>('/api/harness/extensions/mcp/servers', { signal })
}

export function listSessions(limit = 100, signal?: AbortSignal): Promise<TraceBotSession[]> {
  return requestJson<TraceBotSession[]>(`/api/harness/console/sessions?limit=${limit}`, { signal })
}

export function getSessionMessages(
  sessionId: string,
  signal?: AbortSignal,
): Promise<unknown[]> {
  return requestJson<unknown[]>(
    `/api/harness/console/sessions/${encodeURIComponent(sessionId)}/messages`,
    { signal },
  )
}

export function cancelAgent(agentId: string): Promise<void> {
  return requestJson<void>(`/api/agent/${encodeURIComponent(agentId)}/cancel`, {
    method: 'POST',
    body: '{}',
    timeoutMs: 5000,
  })
}

function dispatchSseFrame(
  eventType: string,
  dataLines: string[],
  onEvent: (event: AssistantStreamEvent) => void,
): void {
  const raw = dataLines.join('\n')
  if (!raw) return
  try {
    const parsed = JSON.parse(raw)
    onEvent({ type: eventType || 'message', data: asRecord(parsed) || { value: parsed } })
  } catch {
    // 单个损坏帧不阻断后续流；UI 以最终 done 或错误状态收口。
  }
}

export async function streamAssistantMessage(
  request: AssistantStreamRequest,
  onEvent: (event: AssistantStreamEvent) => void,
  signal?: AbortSignal,
): Promise<void> {
  let response: Response
  try {
    response = await fetch(buildUrl('/api/agent/stream'), {
      method: 'POST',
      headers: {
        Accept: 'text/event-stream',
        'Content-Type': 'application/json',
      },
      body: JSON.stringify(request),
      signal,
    })
  } catch (error) {
    if (signal?.aborted) throw new Error('请求已取消')
    throw new Error(
      error instanceof TypeError
        ? '无法连接本机排查助手，请确认本机服务已启动'
        : '发送到本机排查助手失败',
    )
  }
  if (!response.ok) {
    const text = await response.text().catch(() => '')
    let message = ''
    try {
      const payload = text ? asRecord(JSON.parse(text)) : null
      message = asString(payload?.info) || asString(payload?.message) || asString(payload?.error)
    } catch {
      message = ''
    }
    throw new AssistantHttpError(
      response.status,
      message || `本机排查助手返回 HTTP ${response.status}`,
    )
  }
  assertAssistantEventStream(response.headers.get('content-type'))
  if (!response.body) throw new Error('当前浏览器不支持流式回复')

  const reader = response.body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buffer = ''
  let eventType = ''
  let dataLines: string[] = []

  const feedLine = (rawLine: string) => {
    const line = rawLine.endsWith('\r') ? rawLine.slice(0, -1) : rawLine
    if (line === '') {
      dispatchSseFrame(eventType, dataLines, onEvent)
      eventType = ''
      dataLines = []
      return
    }
    if (line.startsWith(':')) return
    if (line.startsWith('event:')) {
      eventType = line.slice(6).trim()
      return
    }
    if (line.startsWith('data:')) {
      const value = line.slice(5)
      dataLines.push(value.startsWith(' ') ? value.slice(1) : value)
    }
  }

  while (true) {
    const chunk = await reader.read()
    if (chunk.done) break
    buffer += decoder.decode(chunk.value, { stream: true })
    let newline = buffer.indexOf('\n')
    while (newline >= 0) {
      feedLine(buffer.slice(0, newline))
      buffer = buffer.slice(newline + 1)
      newline = buffer.indexOf('\n')
    }
  }
  buffer += decoder.decode()
  if (buffer) {
    for (const line of buffer.split('\n')) feedLine(line)
  }
  dispatchSseFrame(eventType, dataLines, onEvent)
}

export function cleanUserText(value: string): string {
  let text = String(value || '')
    .replace(/<hidden-context>[\s\S]*?<\/hidden-context>/gi, '')
    .replace(/<hidden-context>[\s\S]*$/i, '')
    .trim()
  const marker = text.lastIndexOf('用户原始请求：')
  if (marker >= 0) text = text.slice(marker + '用户原始请求：'.length).trim()
  return text
}

export function splitThink(raw: string): {
  content: string
  reasoning: string
  thinking: boolean
} {
  let source = String(raw || '')
  let reasoning = ''
  source = source.replace(/<think>([\s\S]*?)<\/think>/gi, (_match, inner: string) => {
    const text = String(inner || '').trim()
    if (text) reasoning += `${reasoning ? '\n' : ''}${text}`
    return ''
  })
  const open = source.search(/<think>/i)
  if (open >= 0) {
    const after = source.slice(open + 7)
    const close = after.search(/<\/think>/i)
    if (close >= 0) {
      const text = after.slice(0, close).trim()
      if (text) reasoning += `${reasoning ? '\n' : ''}${text}`
      source = source.slice(0, open) + after.slice(close + 8)
    } else {
      const rest = after.trim()
      if (rest) reasoning += `${reasoning ? '\n' : ''}${rest}`
      return {
        content: source.slice(0, open).replace(/<\/?think>/gi, '').trim(),
        reasoning: reasoning.trim(),
        thinking: true,
      }
    }
  }
  return {
    content: source.replace(/<\/?think>/gi, '').trim(),
    reasoning: reasoning.trim(),
    thinking: false,
  }
}

export function extractImagesFromBlocks(blocks: unknown): AssistantImage[] {
  if (!Array.isArray(blocks)) return []
  const images: AssistantImage[] = []
  for (const raw of blocks) {
    const block = asRecord(raw)
    if (!block || block.kind !== 'image') continue
    const dataUrl = asString(block.dataUrl)
    if (!dataUrl.startsWith('data:image/')) continue
    images.push({
      dataUrl,
      mimeType: asString(block.mimeType) || undefined,
      name: asString(block.name) || undefined,
      sizeBytes: typeof block.sizeBytes === 'number' ? block.sizeBytes : undefined,
    })
  }
  return images
}

function assistantToolResult(value: unknown): unknown {
  if (value == null) return null
  if (typeof value === 'string') {
    try {
      return JSON.parse(value)
    } catch {
      return value
    }
  }
  return value
}

export function mapHistoryMessages(raw: unknown): AssistantMessageItem[] {
  if (!Array.isArray(raw)) return []
  const items: AssistantMessageItem[] = []
  for (const entry of raw) {
    const message = asRecord(entry)
    if (!message) continue
    const role = asString(message.role).toLowerCase()
    const occurredAt = asString(message.occurredAt) || null
    if (role === 'user') {
      items.push({
        id: newAssistantItemId('hist-user'),
        role: 'user',
        content: cleanUserText(asString(message.content)),
        images: extractImagesFromBlocks(message.blocks),
        occurredAt,
      })
      continue
    }
    if (role === 'assistant') {
      let text = asString(message.content)
      let reasoning = ''
      if (Array.isArray(message.blocks)) {
        for (const rawBlock of message.blocks) {
          const block = asRecord(rawBlock)
          if (!block) continue
          if (block.kind === 'reasoning' && typeof block.text === 'string') {
            reasoning += `${reasoning ? '\n' : ''}${block.text}`
          } else if (block.kind === 'text' && typeof block.text === 'string' && !text) {
            text += block.text
          }
        }
      }
      if (!text && !reasoning) continue
      items.push({
        id: newAssistantItemId('hist-assistant'),
        role: 'assistant',
        content: text,
        reasoning,
        streaming: false,
        status: '',
        occurredAt,
      })
      continue
    }
    if (role === 'tool') {
      const blocks = Array.isArray(message.blocks) ? message.blocks : []
      const block = asRecord(blocks[0]) || {}
      items.push({
        id: newAssistantItemId('hist-tool'),
        role: 'tool',
        content: '',
        toolName: asString(block.toolName) || asString(message.toolName) || 'tool',
        callId: asString(block.callId) || asString(message.callId),
        args: block.argsRaw ?? block.args ?? message.args ?? '',
        result: assistantToolResult(block.result ?? message.result),
        toolStatus: asString(block.status) || asString(message.status) || 'done',
        durationMs:
          typeof block.durationMs === 'number'
            ? block.durationMs
            : typeof message.durationMs === 'number'
              ? message.durationMs
              : null,
        occurredAt,
      })
    }
  }
  return items
}

export function mapDoneMessages(raw: unknown): AssistantMessageItem[] {
  if (!Array.isArray(raw)) return []
  const mapped: AssistantMessageItem[] = []
  for (const entry of raw) {
    const message = asRecord(entry)
    if (!message) continue
    const role = asString(message.role).toLowerCase()
    if (role === 'user') {
      mapped.push({
        id: newAssistantItemId('done-user'),
        role: 'user',
        content: cleanUserText(asString(message.content)),
        images: extractImagesFromBlocks(message.blocks),
        occurredAt: new Date().toISOString(),
      })
      continue
    }
    if (role === 'assistant') {
      const content = asString(message.content)
      let reasoning = ''
      if (Array.isArray(message.blocks)) {
        for (const rawBlock of message.blocks) {
          const block = asRecord(rawBlock)
          if (block?.kind === 'reasoning' && typeof block.text === 'string') {
            reasoning += `${reasoning ? '\n' : ''}${block.text}`
          }
        }
      }
      mapped.push({
        id: newAssistantItemId('done-assistant'),
        role: 'assistant',
        content,
        reasoning,
        streaming: false,
        status: '',
        occurredAt: new Date().toISOString(),
      })
      continue
    }
    if (role === 'tool') {
      mapped.push({
        id: newAssistantItemId('done-tool'),
        role: 'tool',
        content: '',
        toolName: asString(message.toolName) || 'tool',
        callId: asString(message.callId),
        args: message.args ?? '',
        result: assistantToolResult(message.result),
        toolStatus: asString(message.status) || 'done',
        durationMs: typeof message.durationMs === 'number' ? message.durationMs : null,
        occurredAt: new Date().toISOString(),
      })
    }
  }
  return mapped
}

export function toolStatusLabel(status: string | undefined): string {
  switch (String(status || '').toLowerCase()) {
    case 'running':
      return '执行中'
    case 'requires_approval':
      return '等待审批'
    case 'success':
      return '成功'
    case 'error':
      return '失败'
    case 'timeout':
      return '超时'
    case 'done':
      return '已调用'
    default:
      return status || '已完成'
  }
}

export function formatToolValue(value: unknown): string {
  if (value == null || value === '') return ''
  if (typeof value === 'string') {
    const trimmed = value.trim()
    if (
      (trimmed.startsWith('{') && trimmed.endsWith('}'))
      || (trimmed.startsWith('[') && trimmed.endsWith(']'))
    ) {
      try {
        return JSON.stringify(JSON.parse(trimmed), null, 2)
      } catch {
        return value
      }
    }
    return value
  }
  try {
    return JSON.stringify(value, null, 2)
  } catch {
    return String(value)
  }
}

export function truncateDisplay(value: string, max = 12000): string {
  return value.length > max ? `${value.slice(0, max)}\n…[截断显示]` : value
}

export function formatDuration(ms: number | null | undefined): string {
  if (ms == null || !Number.isFinite(Number(ms))) return ''
  const value = Number(ms)
  if (value < 1000) return `${value}ms`
  return `${(value / 1000).toFixed(2)}s`
}
