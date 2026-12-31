import { parseTraceBotEntry, TRACEBOT_LOCAL_ENTRY_KEY } from '../../shared/lib/tracebot-entry.ts'

export const DEFAULT_LOCAL_ASSISTANT_URL = 'http://127.0.0.1:8090'
export const ASSISTANT_LOCAL_ENTRY_KEY = 'workbench.assistant.localEntry.v1'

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

export function normalizeAssistantRootEntry(value: string | null | undefined): string | null {
  const parsed = parseTraceBotEntry(value)
  if (!parsed || parsed.scope !== 'local') return null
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
  try {
    const url = new URL(parsed.url)
    const path = url.pathname.replace(/\/+$/, '')
    if (path !== '' && path !== '/tracebot') return null
    return url.origin
  } catch {
    return null
  }
}

export function readAssistantLocalEntry(storage = defaultStorage()): string | null {
  if (!storage) return null
  try {
    const currentRaw = storage.getItem(ASSISTANT_LOCAL_ENTRY_KEY)
    if (currentRaw !== null) {
      const normalized = normalizeLegacyAssistantEntry(currentRaw)
      if (!normalized) return null
      try {
        storage.setItem(ASSISTANT_LOCAL_ENTRY_KEY, normalized)
        storage.removeItem(TRACEBOT_LOCAL_ENTRY_KEY)
      } catch {
        // 存储受限时仍使用已校验的当前页配置。
      }
      return normalized
    }
    const normalized = normalizeLegacyAssistantEntry(storage.getItem(TRACEBOT_LOCAL_ENTRY_KEY))
    if (!normalized) return null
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

export function shouldFallbackToDefaultAssistant(configured: string | null, error: unknown): boolean {
  if (!configured || configured === DEFAULT_LOCAL_ASSISTANT_URL) return false
  if (error && typeof error === 'object' && 'status' in error) return false
  return true
}
