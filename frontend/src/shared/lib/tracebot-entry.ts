export const TRACEBOT_LOCAL_ENTRY_KEY = 'workbench.tracebot.localEntry.v1'

const MAX_ENTRY_LENGTH = 512
const UNSAFE_CHARACTERS = /[\s\u0000-\u001f\u007f\\]/
const AUTHORITY = /^[A-Za-z][A-Za-z0-9+.-]*:\/\/([^/?#]*)(?:[/?#]|$)/
const LOOPBACK_AUTHORITY = /^(?:localhost|127\.0\.0\.1|\[::1\])(?::[1-9]\d{0,4})?$/i

export interface TraceBotEntry {
  url: string
  scope: 'local' | 'server'
}

export function parseTraceBotEntry(value: string | null | undefined): TraceBotEntry | null {
  const raw = (value ?? '').trim()
  if (!raw || raw.length > MAX_ENTRY_LENGTH || UNSAFE_CHARACTERS.test(raw)) return null
  try {
    const url = new URL(raw)
    if ((url.protocol !== 'http:' && url.protocol !== 'https:') || url.username || url.password) {
      return null
    }
    const authority = AUTHORITY.exec(raw)?.[1] ?? ''
    if (!authority || authority.includes('@')) return null
    if (LOOPBACK_AUTHORITY.test(authority)) {
      return { url: url.href, scope: 'local' }
    }
    if (url.protocol !== 'https:' || url.hostname === 'localhost' || url.hostname === '127.0.0.1'
      || url.hostname === '[::1]') {
      return null
    }
    return { url: url.href, scope: 'server' }
  } catch {
    return null
  }
}

export function readLocalTraceBotEntry(): string | null {
  try {
    const parsed = parseTraceBotEntry(localStorage.getItem(TRACEBOT_LOCAL_ENTRY_KEY))
    if (!parsed || parsed.scope !== 'local') {
      localStorage.removeItem(TRACEBOT_LOCAL_ENTRY_KEY)
      return null
    }
    return parsed.url
  } catch {
    return null
  }
}

export function saveLocalTraceBotEntry(value: string): boolean {
  const parsed = parseTraceBotEntry(value)
  if (!parsed || parsed.scope !== 'local') return false
  try {
    localStorage.setItem(TRACEBOT_LOCAL_ENTRY_KEY, parsed.url)
    return true
  } catch {
    return false
  }
}

export function clearLocalTraceBotEntry(): void {
  try {
    localStorage.removeItem(TRACEBOT_LOCAL_ENTRY_KEY)
  } catch {
    // 浏览器禁用本机存储时没有遗留值需要清理。
  }
}
