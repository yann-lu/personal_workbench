import type {
  StewardDraftState,
  StewardFocusContext,
  StewardMessage,
  StewardScopeSession,
  StewardTracker,
  StewardTrackedEntity,
  StewardTrackedListItem,
  StewardTrackedList,
  StewardTrackKind,
  StewardListKind,
} from './types'

export const STEWARD_STORAGE_KEY = 'workbench.steward.state.v1'
export const WORKSPACE_KEY = 'workspace'

const TRACK_KINDS = new Set<StewardTrackKind>([
  'project',
  'issue',
  'requirement',
  'task',
  'standalone',
])
const LIST_KINDS = new Set<StewardListKind>([
  'mixed',
  'issue',
  'requirement',
  'todo',
  'project',
])
const FOCUS_KINDS = new Set<StewardTrackKind>([
  'issue',
  'requirement',
  'task',
  'standalone',
])
const CONTEXT_NEUTRAL_ROUTES = new Set([
  'steward',
  'home',
  'today',
  'knowledge',
  'learning',
  'toolbox',
  'work',
  'settings',
  'capabilities',
  'local-library',
  'search',
  'issues',
  'resources',
  'inbox',
  'not-found',
])
const MAX_ENTITIES = 24
const MAX_LISTS = 8
const MAX_LIST_ITEMS = 12
const MAX_TURN = 1_000_000

export interface StewardPersistedState {
  scopeKey: string
  sessions: Record<string, StewardScopeSession>
  drafts: Record<string, StewardDraftState>
  trackers: Record<string, StewardTracker>
  focus: StewardFocusContext | null
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return Boolean(value) && typeof value === 'object' && !Array.isArray(value)
}

function validId(value: unknown): value is number {
  return Number.isInteger(value) && Number(value) > 0
}

function shortText(value: unknown): string | null {
  if (typeof value !== 'string') return null
  const text = value.trim()
  return text || null
}

function normalizeId(value: unknown): number | null {
  return validId(value) ? Number(value) : null
}

export function emptyStewardTracker(): StewardTracker {
  return { version: 1, turn: 0, entities: [], lists: [] }
}

function normalizeEntity(raw: unknown): StewardTrackedEntity | null {
  if (!isRecord(raw)) return null
  if (!TRACK_KINDS.has(raw.kind as StewardTrackKind) || !validId(raw.id)) return null
  const title = shortText(raw.title)
  if (!title) return null
  const turn = Number.isInteger(raw.sourceTurn) && Number(raw.sourceTurn) >= 0
    ? Math.min(Number(raw.sourceTurn), MAX_TURN)
    : 0
  return {
    kind: raw.kind as StewardTrackKind,
    id: Number(raw.id),
    title: title.slice(0, 60),
    projectId: normalizeId(raw.projectId),
    projectName: shortText(raw.projectName)?.slice(0, 30) || null,
    sourceTurn: turn,
  }
}

function normalizeListItem(raw: unknown): StewardTrackedListItem | null {
  if (!isRecord(raw)) return null
  if (!TRACK_KINDS.has(raw.kind as StewardTrackKind) || !validId(raw.id)) return null
  const title = shortText(raw.title)
  if (!title) return null
  return {
    kind: raw.kind as StewardTrackKind,
    id: Number(raw.id),
    title: title.slice(0, 60),
    projectId: normalizeId(raw.projectId),
    projectName: shortText(raw.projectName)?.slice(0, 30) || null,
  }
}

function normalizeList(raw: unknown): StewardTrackedList | null {
  if (!isRecord(raw)) return null
  if (!LIST_KINDS.has(raw.kind as StewardListKind)) return null
  const listId = shortText(raw.listId)
  const label = shortText(raw.label)
  if (!listId || !label || !Array.isArray(raw.items)) return null
  const items = raw.items
    .map(normalizeListItem)
    .filter((item): item is StewardTrackedListItem => Boolean(item))
    .slice(0, MAX_LIST_ITEMS)
  const turn = Number.isInteger(raw.turn) && Number(raw.turn) >= 0
    ? Math.min(Number(raw.turn), MAX_TURN)
    : 0
  return {
    listId: listId.slice(0, 64),
    kind: raw.kind as StewardListKind,
    label: label.slice(0, 60),
    projectId: normalizeId(raw.projectId),
    projectName: shortText(raw.projectName)?.slice(0, 30) || null,
    turn,
    items,
  }
}

export function normalizeStewardTracker(raw: unknown): StewardTracker {
  if (!isRecord(raw) || raw.version !== 1) return emptyStewardTracker()
  const turn = Number.isInteger(raw.turn) && Number(raw.turn) >= 0
    ? Math.min(Number(raw.turn), MAX_TURN)
    : 0
  const entities = Array.isArray(raw.entities)
    ? raw.entities
      .map(normalizeEntity)
      .filter((item): item is StewardTrackedEntity => item !== null && item.sourceTurn <= turn)
      .slice(-MAX_ENTITIES)
    : []
  const lists = Array.isArray(raw.lists)
    ? raw.lists
      .map(normalizeList)
      .filter((item): item is StewardTrackedList => item !== null && item.turn <= turn)
      .slice(-MAX_LISTS)
    : []
  return { version: 1, turn, entities, lists }
}

export function normalizeFocusContext(raw: unknown): StewardFocusContext | null {
  if (!isRecord(raw)) return null
  if (!FOCUS_KINDS.has(raw.kind as StewardTrackKind) || !validId(raw.id)) return null
  return {
    kind: raw.kind as StewardTrackKind,
    id: Number(raw.id),
    title: shortText(raw.title)?.slice(0, 160) || undefined,
    status: shortText(raw.status) || null,
    href: typeof raw.href === 'string' && raw.href.startsWith('/') ? raw.href : null,
    projectId: normalizeId(raw.projectId),
    projectName: shortText(raw.projectName)?.slice(0, 120) || null,
  }
}

function normalizeScopeKey(raw: unknown): string {
  if (raw === WORKSPACE_KEY) return WORKSPACE_KEY
  if (typeof raw !== 'string' || !raw.startsWith('project:')) return WORKSPACE_KEY
  const id = Number(raw.slice('project:'.length))
  return Number.isInteger(id) && id > 0 ? `project:${id}` : WORKSPACE_KEY
}

function normalizeSessions(raw: unknown): Record<string, StewardScopeSession> {
  const sessions: Record<string, StewardScopeSession> = {}
  if (!isRecord(raw)) return sessions
  for (const [key, session] of Object.entries(raw)) {
    if (!isRecord(session) || !Array.isArray(session.messages)) continue
    const messages = session.messages
      .filter((message): message is StewardMessage => (
        isRecord(message)
        && (message.role === 'user' || message.role === 'assistant')
        && typeof message.text === 'string'
      ))
      .map((message) => {
        if (message.status === 'loading' && message.role === 'assistant') {
          return {
            ...message,
            status: 'error' as const,
            error: '上次请求在刷新时中断，请重试。',
          }
        }
        return message
      })
    sessions[key] = { messages }
  }
  return sessions
}

function normalizeDrafts(raw: unknown): Record<string, StewardDraftState> {
  const drafts: Record<string, StewardDraftState> = {}
  if (!isRecord(raw)) return drafts
  for (const [key, rawState] of Object.entries(raw)) {
    if (!isRecord(rawState) || !isRecord(rawState.draft)) continue
    const state = rawState as unknown as StewardDraftState
    if (state.status === 'confirming') {
      drafts[key] = {
        ...state,
        status: 'failed',
        attempted: true,
        error: '上次确认被页面刷新中断。请先重试，系统不会重复写入；或取消草稿。',
      }
    } else {
      drafts[key] = state
    }
  }
  return drafts
}

export function loadStewardPersisted(raw: string | null): StewardPersistedState {
  const empty: StewardPersistedState = {
    scopeKey: WORKSPACE_KEY,
    sessions: {},
    drafts: {},
    trackers: {},
    focus: null,
  }
  if (!raw) return empty
  try {
    const parsed = JSON.parse(raw) as unknown
    if (!isRecord(parsed)) return empty
    const trackers: Record<string, StewardTracker> = {}
    if (isRecord(parsed.trackers)) {
      for (const [key, value] of Object.entries(parsed.trackers)) {
        const tracker = normalizeStewardTracker(value)
        if (tracker.entities.length || tracker.lists.length || tracker.turn > 0) {
          trackers[key] = tracker
        }
      }
    }
    return {
      scopeKey: normalizeScopeKey(parsed.scopeKey),
      sessions: normalizeSessions(parsed.sessions),
      drafts: normalizeDrafts(parsed.drafts),
      trackers,
      focus: normalizeFocusContext(parsed.focus),
    }
  } catch {
    return empty
  }
}

export function isContextNeutralRoute(routeName: unknown): boolean {
  return typeof routeName === 'string' && CONTEXT_NEUTRAL_ROUTES.has(routeName)
}

export function focusBelongsToScope(
  focus: StewardFocusContext | null,
  projectId: number | null,
): boolean {
  if (!focus) return true
  if (projectId === null) return true
  return Number(focus.projectId) === projectId
}

export function latestTrackerPreviousRefs(tracker: StewardTracker): {
  kind: 'issue' | 'requirement' | 'task' | 'standalone'
  id: number
}[] {
  for (let index = tracker.lists.length - 1; index >= 0; index -= 1) {
    const refs = tracker.lists[index].items
      .filter((item): item is StewardTrackedListItem & {
        kind: 'issue' | 'requirement' | 'task' | 'standalone'
      } => (
        item.kind === 'issue'
        || item.kind === 'requirement'
        || item.kind === 'task'
        || item.kind === 'standalone'
      ))
      .slice(0, 12)
      .map((item) => ({ kind: item.kind, id: item.id }))
    if (refs.length) return refs
  }
  return []
}

export function appendTrackerRecords(
  raw: StewardTracker,
  records: StewardTrackedListItem[],
): StewardTracker {
  const tracker = normalizeStewardTracker(raw)
  if (!records.length) return tracker
  const turn = Math.min(tracker.turn + 1, MAX_TURN)
  const entities = tracker.entities.map((item) => ({ ...item }))
  for (const record of records) {
    if (!TRACK_KINDS.has(record.kind) || !validId(record.id) || !shortText(record.title)) continue
    const entity: StewardTrackedEntity = {
      kind: record.kind,
      id: record.id,
      title: record.title.slice(0, 60),
      projectId: normalizeId(record.projectId),
      projectName: shortText(record.projectName)?.slice(0, 30) || null,
      sourceTurn: turn,
    }
    const existing = entities.findIndex((item) => item.kind === entity.kind && item.id === entity.id)
    if (existing >= 0) entities.splice(existing, 1)
    entities.push(entity)
  }
  return {
    version: 1,
    turn,
    entities: entities.slice(-MAX_ENTITIES),
    lists: tracker.lists.map((list) => ({ ...list, items: list.items.map((item) => ({ ...item })) })),
  }
}
