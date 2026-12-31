export interface AssistantJsonEnvelope {
  code: string
  info?: unknown
  data: unknown
  [key: string]: unknown
}

function mediaType(contentType: string | null | undefined): string {
  return String(contentType || '').split(';', 1)[0].trim().toLowerCase()
}

function isJsonMediaType(value: string): boolean {
  return value === 'application/json' || value.endsWith('+json')
}

export function parseAssistantJsonEnvelope(
  contentType: string | null | undefined,
  text: string,
): AssistantJsonEnvelope {
  if (!isJsonMediaType(mediaType(contentType))) {
    throw new Error('本机排查助手同源代理返回了非 JSON 响应，请检查 /__tracebot 配置后重试')
  }
  let payload: unknown
  try {
    payload = text ? JSON.parse(text) : null
  } catch {
    throw new Error('本机排查助手同源代理返回了无效的 JSON 内容，请检查 /__tracebot 配置后重试')
  }
  if (!payload || typeof payload !== 'object' || Array.isArray(payload)) {
    throw new Error('本机排查助手同源代理返回了无效的响应结构，请检查 /__tracebot 配置后重试')
  }
  const record = payload as Record<string, unknown>
  if (typeof record.code !== 'string' || !('data' in record)) {
    throw new Error('本机排查助手同源代理返回了不完整的响应结构，请检查 /__tracebot 配置后重试')
  }
  return record as AssistantJsonEnvelope
}

export function assertAssistantEventStream(contentType: string | null | undefined): void {
  if (mediaType(contentType) !== 'text/event-stream') {
    throw new Error('本机排查助手同源代理返回了非 SSE 响应，请检查 /__tracebot 配置后重试')
  }
}
