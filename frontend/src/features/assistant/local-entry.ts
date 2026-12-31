import { parseTraceBotEntry, TRACEBOT_LOCAL_ENTRY_KEY } from '../../shared/lib/tracebot-entry.ts'

export const DEFAULT_LOCAL_ASSISTANT_URL = 'http://127.0.0.1:8090'
export const ASSISTANT_LOCAL_ENTRY_KEY = 'workbench.assistant.localEntry.v1'
export const LOOPBACK_ASSISTANT_PROXY_PATH = '/__tracebot'

const LOOPBACK_HOSTS = new Set(['127.0.0.1', 'localhost', '[::1]', '::1'])
// V3/V4 预览期遗留的回环端口，不应继续作为生产入口请求。
const OBSOLETE_PREVIEW_PORTS = new Set(['19173', '19182', '19373', '19382', '19390', '19573', '19582'])

export interface AssistantEntryStorage {
  getItem(key: string): string | null
  setItem(key: string, value: string): void
  removeItem(key: string): void
}

function defaultStorage(): AssistantEntryStorage | null {
  try {
    return typeof localStorage === 'undefined' ? null : localStorage
  } catch {
    return null
  }
}

type PageLocation = Pick<Location, 'protocol' | 'hostname'>

function defaultPageLocation(): PageLocation | null {
  try {
    return typeof window === 'undefined' ? null : window.location
  } catch {
    return null
  }
}

export function isLoopbackAssistantPage(locationLike: PageLocation | null = defaultPageLocation()): boolean {
  if (!locationLike) return false
  if (locationLike.protocol !== 'http:' && locationLike.protocol !== 'https:') return false
  return LOOPBACK_HOSTS.has(String(locationLike.hostname).toLowerCase())
}

function parsedLoopbackEntry(value: string | null | undefined): URL | null {
  const parsed = parseTraceBotEntry(value)
  if (!parsed || parsed.scope !== 'local') return null
  try {
    const url = new URL(parsed.url)
    return LOOPBACK_HOSTS.has(url.hostname.toLowerCase()) ? url : null
  } catch {
    return null
  }
}

function isObsoletePreviewEntry(value: string | null | undefined): boolean {
  const url = parsedLoopbackEntry(value)
  return Boolean(url && OBSOLETE_PREVIEW_PORTS.has(url.port))
}

function isDefaultAssistantRoot(value: string | null | undefined): boolean {
  const url = parsedLoopbackEntry(value)
  return Boolean(url && url.port === '8090' && (url.pathname === '/' || url.pathname === ''))
}

export function normalizeAssistantRootEntry(value: string | null | undefined): string | null {
  const parsed = parseTraceBotEntry(value)
  if (!parsed || parsed.scope !== 'local') return null
  if (isObsoletePreviewEntry(value)) return null
  try {
    const url = new URL(parsed.url)
    if (url.pathname !== '/' && url.pathname !== '') return null
    return url.origin
  } catch {
    return null
  }
}

function normalizeLegacyAssistantEntry(value: string | null | undefined): string | null {
  const parsed = parseTraceBotEntry(value)
  if (!parsed || parsed.scope !== 'local') return null
  if (isObsoletePreviewEntry(value)) return null
  try {
    const url = new URL(parsed.url)
    const path = url.pathname.replace(/\/+$/, '')
    if (path !== '' && path !== '/tracebot') return null
    return url.origin
  } catch {
    return null
  }
}

function clearStoredEntries(storage: AssistantEntryStorage): void {
  try {
    storage.removeItem(ASSISTANT_LOCAL_ENTRY_KEY)
    storage.removeItem(TRACEBOT_LOCAL_ENTRY_KEY)
  } catch {
    // 存储受限时没有可清理的遗留值。
  }
}

export function readAssistantLocalEntry(storage = defaultStorage()): string | null {
  if (!storage) return null
  try {
    const currentRaw = storage.getItem(ASSISTANT_LOCAL_ENTRY_KEY)
    if (currentRaw !== null) {
      const normalized = normalizeLegacyAssistantEntry(currentRaw)
      if (!normalized) {
        clearStoredEntries(storage)
        return null
      }
      try {
        storage.setItem(ASSISTANT_LOCAL_ENTRY_KEY, normalized)
        storage.removeItem(TRACEBOT_LOCAL_ENTRY_KEY)
      } catch {
        // 存储受限时仍使用已校验的当前页配置。
      }
      return normalized
    }
    const normalized = normalizeLegacyAssistantEntry(storage.getItem(TRACEBOT_LOCAL_ENTRY_KEY))
    if (!normalized) {
      clearStoredEntries(storage)
      return null
    }
    try {
      storage.setItem(ASSISTANT_LOCAL_ENTRY_KEY, normalized)
      storage.removeItem(TRACEBOT_LOCAL_ENTRY_KEY)
    } catch {
      // 无法迁移时仍允许当前页面使用归一后的根地址。
    }
    return normalized
  } catch {
    return null
  }
}

export function saveAssistantLocalEntry(
  value: string,
  storage = defaultStorage(),
): string | null {
  const normalized = normalizeAssistantRootEntry(value)
  if (!normalized || !storage) return null
  try {
    storage.setItem(ASSISTANT_LOCAL_ENTRY_KEY, normalized)
    storage.removeItem(TRACEBOT_LOCAL_ENTRY_KEY)
    return normalized
  } catch {
    return null
  }
}

export function clearAssistantLocalEntry(storage = defaultStorage()): void {
  if (!storage) return
  try {
    storage.removeItem(ASSISTANT_LOCAL_ENTRY_KEY)
    storage.removeItem(TRACEBOT_LOCAL_ENTRY_KEY)
  } catch {
    // 无本机存储权限时没有需要清理的值。
  }
}

export function assistantDisplayUrl(storage = defaultStorage()): string {
  return readAssistantLocalEntry(storage) || DEFAULT_LOCAL_ASSISTANT_URL
}

export function assistantFallbackBase(
  locationLike: PageLocation | null = defaultPageLocation(),
): string {
  return isLoopbackAssistantPage(locationLike)
    ? LOOPBACK_ASSISTANT_PROXY_PATH
    : DEFAULT_LOCAL_ASSISTANT_URL
}

export function resolveAssistantApiBase(
  locationLike: PageLocation | null = defaultPageLocation(),
  storage = defaultStorage(),
): string {
  const custom = readAssistantLocalEntry(storage)
  if (custom && !isDefaultAssistantRoot(custom)) return custom
  return assistantFallbackBase(locationLike)
}

export function resolveAssistantRequestBase(
  baseOverride?: string,
  locationLike: PageLocation | null = defaultPageLocation(),
  storage = defaultStorage(),
): string {
  if (!baseOverride) return resolveAssistantApiBase(locationLike, storage)
  if (baseOverride === LOOPBACK_ASSISTANT_PROXY_PATH) return LOOPBACK_ASSISTANT_PROXY_PATH
  if (baseOverride === DEFAULT_LOCAL_ASSISTANT_URL) {
    return assistantFallbackBase(locationLike)
  }
  const normalized = normalizeAssistantRootEntry(baseOverride)
  if (!normalized || isDefaultAssistantRoot(normalized)) {
    return assistantFallbackBase(locationLike)
  }
  return normalized
}

export function shouldFallbackToDefaultAssistant(configured: string | null, error: unknown): boolean {
  if (!configured || isDefaultAssistantRoot(configured)) return false
  if (error && typeof error === 'object' && 'status' in error) return false
  return true
}
