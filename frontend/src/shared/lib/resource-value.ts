const SENSITIVE_KEYWORDS =
  /(令牌|密钥|密码|凭证|凭据|口令|token|secret|password|passwd|api[-_\s]?key|access[-_\s]?key|credential)/i

const SENSITIVE_PREFIX = /^(?:sk-|wb_|ghp_|gho_|glpat-|xox[baprs]-|Bearer\s)/i

const OPAQUE_TOKEN = /^[A-Za-z0-9._~+/=-]{32,}$/

export interface ResourceValueFields {
  name?: string | null
  url?: string | null
  description?: string | null
  category?: string | null
  tags?: string | null
}

export function isHttpLink(value: string | null | undefined): boolean {
  const raw = (value ?? '').trim()
  if (!raw) return false
  try {
    const url = new URL(raw)
    return (url.protocol === 'http:' || url.protocol === 'https:') && Boolean(url.hostname)
  } catch {
    return false
  }
}

export function isSensitiveResource(item: ResourceValueFields): boolean {
  if (isHttpLink(item.url)) return false
  const meta = [item.name, item.description, item.category, item.tags].filter(Boolean).join(' ')
  const raw = (item.url ?? '').trim()
  if (SENSITIVE_KEYWORDS.test(meta) || SENSITIVE_PREFIX.test(raw)) return true
  return OPAQUE_TOKEN.test(raw) && /[A-Za-z]/.test(raw) && /\d/.test(raw)
}

export function maskResourceValue(value: string | null | undefined): string {
  const raw = value ?? ''
  if (!raw) return ''
  return '•'.repeat(Math.min(Math.max(raw.length, 8), 24))
}
