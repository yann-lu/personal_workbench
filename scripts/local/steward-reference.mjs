import crypto from 'node:crypto'
import { HttpError } from './learning-gateway.mjs'

export const TRACK_KINDS = new Set(['project', 'issue', 'requirement', 'task', 'standalone'])
export const LIST_KINDS = new Set(['mixed', 'issue', 'requirement', 'todo', 'project'])
export const MAX_TRACKER_ENTITIES = 24
export const MAX_TRACKER_LISTS = 8
export const MAX_TRACKER_LIST_ITEMS = 12

const MAX_TITLE = 60
const MAX_PROJECT_NAME = 30
const MAX_LIST_ID = 64
const MAX_TURN = 1_000_000

const GROUP_LABELS = {
  project: '项目',
  issue: '问题',
  requirement: '需求',
  task: '任务',
  standalone: '待办',
  todo: '待办',
}

const KIND_LABELS = {
  project: '项目',
  issue: '问题',
  requirement: '需求',
  task: '任务',
  standalone: '待办',
}

const TYPE_PATTERNS = [
  ['standalone', /^(?:独立(?:待办|任务)|无项目(?:待办|任务))/],
  ['requirement', /^需求/],
  ['issue', /^问题/],
  ['todo', /^(?:待办|事项)/],
  ['task', /^任务/],
  ['project', /^项目/],
]

const CN_DIGITS = {
  一: 1,
  二: 2,
  两: 2,
  三: 3,
  四: 4,
  五: 5,
  六: 6,
  七: 7,
  八: 8,
  九: 9,
}

const NUMBER_PATTERN = '(?:\\d{1,3}|[一二三四五六七八九十两]{1,4})'
const ORDINAL_RE = new RegExp(
  `(排\\s*第?\\s*|第\\s*)(${NUMBER_PATTERN})\\s*(?:个|条|项|件)?(?![次步天年月周阶段版本层批])`,
  'i',
)
const LAST_RE = /最后(?:一个|那个|一条|一项|一件)/
const PREVIOUS_RE = /(?:上|前)一个/
const DEMO_RE = /(?:刚才|刚刚|上面|前面|之前)(?:的)?(?:那(?:个|条|项|件))?|(?:那|这)(?:个|条|项|件)/
const PRONOUN_RE = /它|该(?:问题|需求|任务|项目)/

export function emptyTracker() {
  return { version: 1, turn: 0, entities: [], lists: [] }
}

function validId(value) {
  return Number.isInteger(value) && value > 0 && value <= 2_147_483_647
}

function optionalId(value) {
  return value === null || value === undefined ? null : value
}

function shortString(value, max = MAX_TITLE) {
  if (value === null || value === undefined) return null
  if (typeof value !== 'string') return null
  const text = value.trim()
  return text ? text.slice(0, max) : null
}

function shortProjectName(value) {
  return shortString(value, MAX_PROJECT_NAME)
}

function rejectExtraKeys(value, allowed, label) {
  if (!value || typeof value !== 'object' || Array.isArray(value)) {
    throw new HttpError(400, `${label}格式无效`)
  }
  if (Object.keys(value).some((key) => !allowed.includes(key))) {
    throw new HttpError(400, `${label}包含不支持的字段`)
  }
}

function normalizeEntity(raw) {
  rejectExtraKeys(raw, ['kind', 'id', 'title', 'projectId', 'projectName', 'sourceTurn'], '会话实体')
  if (!TRACK_KINDS.has(raw.kind) || !validId(raw.id)) {
    throw new HttpError(400, '会话实体无效')
  }
  if (typeof raw.title !== 'string' || !raw.title.trim()) {
    throw new HttpError(400, '会话实体标题无效')
  }
  const projectId = optionalId(raw.projectId)
  if (projectId !== null && !validId(projectId)) {
    throw new HttpError(400, '会话实体所属项目无效')
  }
  if (raw.projectName !== undefined && raw.projectName !== null && typeof raw.projectName !== 'string') {
    throw new HttpError(400, '会话实体项目名称无效')
  }
  if (!Number.isInteger(raw.sourceTurn) || raw.sourceTurn < 0 || raw.sourceTurn > MAX_TURN) {
    throw new HttpError(400, '会话实体轮次无效')
  }
  return {
    kind: raw.kind,
    id: raw.id,
    title: shortString(raw.title),
    projectId,
    projectName: shortProjectName(raw.projectName),
    sourceTurn: raw.sourceTurn,
  }
}

function normalizeListItem(raw) {
  rejectExtraKeys(raw, ['kind', 'id', 'title', 'projectId', 'projectName'], '列表条目')
  if (!TRACK_KINDS.has(raw.kind) || !validId(raw.id)) {
    throw new HttpError(400, '列表条目无效')
  }
  if (typeof raw.title !== 'string' || !raw.title.trim()) {
    throw new HttpError(400, '列表条目标题无效')
  }
  const projectId = optionalId(raw.projectId)
  if (projectId !== null && !validId(projectId)) {
    throw new HttpError(400, '列表条目所属项目无效')
  }
  if (raw.projectName !== undefined && raw.projectName !== null && typeof raw.projectName !== 'string') {
    throw new HttpError(400, '列表条目项目名称无效')
  }
  return {
    kind: raw.kind,
    id: raw.id,
    title: shortString(raw.title),
    projectId,
    projectName: shortProjectName(raw.projectName),
  }
}

function normalizeList(raw) {
  rejectExtraKeys(raw, ['listId', 'kind', 'label', 'projectId', 'projectName', 'turn', 'items'], '最近列表')
  if (!LIST_KINDS.has(raw.kind)) throw new HttpError(400, '最近列表类型无效')
  if (typeof raw.listId !== 'string' || !raw.listId.trim() || raw.listId.trim().length > MAX_LIST_ID) {
    throw new HttpError(400, '最近列表标识无效')
  }
  if (typeof raw.label !== 'string' || !raw.label.trim()) throw new HttpError(400, '最近列表名称无效')
  const projectId = optionalId(raw.projectId)
  if (projectId !== null && !validId(projectId)) throw new HttpError(400, '最近列表所属项目无效')
  if (!Number.isInteger(raw.turn) || raw.turn < 0 || raw.turn > MAX_TURN) {
    throw new HttpError(400, '最近列表轮次无效')
  }
  if (!Array.isArray(raw.items) || raw.items.length > MAX_TRACKER_LIST_ITEMS) {
    throw new HttpError(400, '最近列表条目无效')
  }
  return {
    listId: raw.listId.trim(),
    kind: raw.kind,
    label: shortString(raw.label),
    projectId,
    projectName: shortProjectName(raw.projectName),
    turn: raw.turn,
    items: raw.items.map(normalizeListItem),
  }
}

export function validateTracker(raw) {
  if (raw === undefined || raw === null) return emptyTracker()
  rejectExtraKeys(raw, ['version', 'turn', 'entities', 'lists'], '会话追踪状态')
  if (raw.version !== 1) throw new HttpError(400, '会话追踪状态版本无效')
  if (!Number.isInteger(raw.turn) || raw.turn < 0 || raw.turn > MAX_TURN) {
    throw new HttpError(400, '会话追踪轮次无效')
  }
  if (!Array.isArray(raw.entities) || raw.entities.length > MAX_TRACKER_ENTITIES) {
    throw new HttpError(400, '会话实体列表无效')
  }
  if (!Array.isArray(raw.lists) || raw.lists.length > MAX_TRACKER_LISTS) {
    throw new HttpError(400, '最近列表状态无效')
  }
  const entities = raw.entities.map(normalizeEntity)
  const lists = raw.lists.map(normalizeList)
  if (entities.some((item) => item.sourceTurn > raw.turn)) {
    throw new HttpError(400, '会话实体轮次超过会话状态')
  }
  if (lists.some((item) => item.turn > raw.turn)) {
    throw new HttpError(400, '最近列表轮次超过会话状态')
  }
  return { version: 1, turn: raw.turn, entities, lists }
}

export function advanceTracker(base, { sourceTurn, entities = [], lists = [], focus = null }) {
  const tracker = validateTracker(base)
  const next = {
    version: 1,
    turn: Math.max(tracker.turn, sourceTurn),
    entities: tracker.entities.map((item) => ({ ...item })),
    lists: tracker.lists.map((item) => ({ ...item, items: item.items.map((row) => ({ ...row })) })),
  }
  for (const raw of entities) {
    if (!raw || !TRACK_KINDS.has(raw.kind) || !validId(raw.id)) continue
    const title = shortString(raw.title)
    if (!title) continue
    const entity = {
      kind: raw.kind,
      id: raw.id,
      title,
      projectId: optionalId(raw.projectId),
      projectName: shortProjectName(raw.projectName),
      sourceTurn,
    }
    const existing = next.entities.findIndex((item) => item.kind === entity.kind && item.id === entity.id)
    if (existing >= 0) next.entities.splice(existing, 1)
    next.entities.push(entity)
  }
  if (next.entities.length > MAX_TRACKER_ENTITIES) {
    next.entities.splice(0, next.entities.length - MAX_TRACKER_ENTITIES)
  }
  for (const raw of lists) {
    if (!raw || !LIST_KINDS.has(raw.kind)) continue
    const items = Array.isArray(raw.items)
      ? raw.items
        .filter((item) => item && TRACK_KINDS.has(item.kind) && validId(item.id) && shortString(item.title))
        .slice(0, MAX_TRACKER_LIST_ITEMS)
        .map((item) => ({
          kind: item.kind,
          id: item.id,
          title: shortString(item.title),
          projectId: optionalId(item.projectId),
          projectName: shortProjectName(item.projectName),
        }))
      : []
    if (!items.length) continue
    next.lists.push({
      listId: raw.listId || crypto.randomUUID(),
      kind: raw.kind,
      label: shortString(raw.label) || '记录列表',
      projectId: optionalId(raw.projectId),
      projectName: shortProjectName(raw.projectName),
      turn: sourceTurn,
      items,
    })
  }
  if (next.lists.length > MAX_TRACKER_LISTS) {
    next.lists.splice(0, next.lists.length - MAX_TRACKER_LISTS)
  }
  return next
}

function parseChineseNumber(raw) {
  if (/^\d+$/.test(raw)) return Number(raw)
  if (raw === '十') return 10
  if (raw.includes('十')) {
    const [head, tail] = raw.split('十')
    const tens = head ? CN_DIGITS[head] : 1
    const units = tail ? CN_DIGITS[tail] : 0
    if (tens === undefined || units === undefined) return null
    return tens * 10 + units
  }
  return raw.length === 1 ? (CN_DIGITS[raw] ?? null) : null
}

function detectTypeAt(text, start) {
  const tail = text
    .slice(start, start + 12)
    .replace(/^(?:(?:那|这)(?:个|条|项|件))?[的之\s]*/, '')
  for (const [group, pattern] of TYPE_PATTERNS) {
    if (pattern.test(tail)) return group
  }
  return null
}

export function detectReferenceIntent(input) {
  const text = String(input || '').trim()
  if (!text) return { detected: false }

  {
    const match = ORDINAL_RE.exec(text)
    if (match) {
      const ordinal = parseChineseNumber(match[2])
      if (ordinal !== null && ordinal > 0) {
        return {
          detected: true,
          mode: 'ordinal',
          ordinal,
          type: detectTypeAt(text, match.index + match[0].length),
          phrase: match[0].trim(),
        }
      }
    }
  }
  {
    const match = LAST_RE.exec(text)
    if (match) {
      return {
        detected: true,
        mode: 'ordinal',
        ordinal: 'last',
        type: detectTypeAt(text, match.index + match[0].length),
        phrase: match[0],
      }
    }
  }
  {
    const match = PREVIOUS_RE.exec(text)
    if (match) {
      return {
        detected: true,
        mode: 'previous',
        type: detectTypeAt(text, match.index + match[0].length),
        phrase: match[0],
      }
    }
  }
  {
    const match = DEMO_RE.exec(text)
    if (match) {
      const type = detectTypeAt(text, match.index + match[0].length)
      return {
        detected: true,
        mode: type ? 'type' : 'pronoun',
        type,
        phrase: match[0],
      }
    }
  }
  {
    const match = PRONOUN_RE.exec(text)
    if (match) {
      const type = detectTypeAt(text, match.index + match[0].length)
      return {
        detected: true,
        mode: type ? 'type' : 'pronoun',
        type,
        phrase: match[0],
      }
    }
  }
  return { detected: false }
}

function matchGroup(kind, group) {
  if (!group) return true
  if (group === 'todo') return kind === 'task' || kind === 'standalone'
  return kind === group
}

function kindLabel(kind) {
  return KIND_LABELS[kind] || kind
}

function groupLabel(group) {
  return GROUP_LABELS[group] || '记录'
}

function candidateOf(item) {
  return {
    kind: item.kind,
    id: item.id,
    title: item.title,
    projectId: item.projectId ?? null,
    projectName: item.projectName ?? null,
    sourceTurn: item.sourceTurn ?? item.turn ?? 0,
  }
}

function matchesScope(entity, scopeProjectId) {
  if (scopeProjectId === null || scopeProjectId === undefined) return true
  if (entity.kind === 'project') return entity.id === scopeProjectId
  return entity.projectId === scopeProjectId
}

function makePrompt(phrase, candidates) {
  const lines = candidates.slice(0, 3).map((item, index) => (
    `${index + 1}. ${kindLabel(item.kind)}「${item.title}」${item.projectName ? `（${item.projectName}）` : ''}`
  ))
  return `“${phrase}”可能指多条记录，请回一句选择，例如“第1个”或直接点名：\n${lines.join('\n')}`
}

function chooseLatestEntity(entities, group, focus, phrase) {
  if (focus && matchGroup(focus.kind, group)) {
    return { status: 'resolved', candidate: candidateOf(focus), phrase }
  }
  const matches = entities.filter((item) => matchGroup(item.kind, group))
  if (!matches.length) return null
  const newestTurn = Math.max(...matches.map((item) => item.sourceTurn))
  const newest = matches.filter((item) => item.sourceTurn === newestTurn)
  if (newest.length === 1) {
    return { status: 'resolved', candidate: candidateOf(newest[0]), phrase }
  }
  const unique = []
  for (const item of newest) {
    if (!unique.some((row) => row.kind === item.kind && row.id === item.id)) unique.push(item)
  }
  if (unique.length === 1) {
    return { status: 'resolved', candidate: candidateOf(unique[0]), phrase }
  }
  return { status: 'ambiguous', candidates: unique.slice(0, 3).map(candidateOf), prompt: makePrompt(phrase, unique), phrase }
}

function buildPreviousList(previous) {
  const rows = (previous || []).filter((item) => item && TRACK_KINDS.has(item.kind) && validId(item.id) && item.available !== false)
  if (!rows.length) return null
  const kinds = new Set(rows.map((item) => item.kind))
  let kind = 'mixed'
  if (kinds.size === 1) {
    const only = [...kinds][0]
    kind = only === 'task' || only === 'standalone' ? 'todo' : only
  }
  return {
    listId: 'previous-results',
    kind,
    label: '上一轮结果',
    projectId: null,
    projectName: null,
    turn: 0,
    items: rows.map((item) => ({
      kind: item.kind,
      id: item.id,
      title: item.title || `${kindLabel(item.kind)} #${item.id}`,
      projectId: item.card?.projectId ?? null,
      projectName: item.projectName ?? null,
    })),
  }
}

function listItemsForScope(list, scopeProjectId) {
  return list.items.filter((item) => matchesScope(item, scopeProjectId))
}

function resolveOrdinal(intent, lists, projects, scopeProjectId, phrase) {
  const group = intent.type
  let list = null
  if (group) {
    for (let index = lists.length - 1; index >= 0; index -= 1) {
      const candidate = lists[index]
      const items = listItemsForScope(candidate, scopeProjectId).filter((item) => matchGroup(item.kind, group))
      if (items.length) {
        list = { ...candidate, items }
        break
      }
    }
    if (!list && group === 'project') {
      const allowed = scopeProjectId === null
        ? projects
        : projects.filter((project) => Number(project.id) === scopeProjectId)
      if (allowed.length) {
        list = {
          listId: 'active-projects',
          kind: 'project',
          label: '活跃项目',
          projectId: scopeProjectId,
          projectName: null,
          turn: 0,
          items: allowed.map((project) => ({
            kind: 'project',
            id: Number(project.id),
            title: project.name,
            projectId: Number(project.id),
            projectName: project.name,
          })),
        }
      }
    }
  } else {
    for (let index = lists.length - 1; index >= 0; index -= 1) {
      const items = listItemsForScope(lists[index], scopeProjectId)
      if (items.length) {
        list = { ...lists[index], items }
        break
      }
    }
  }
  if (!list) {
    if (group) {
      const latest = lists.length ? [...lists].reverse().find((item) => listItemsForScope(item, scopeProjectId).length) : null
      if (latest) {
        const label = latest.label || groupLabel(latest.kind)
        return {
          status: 'none',
          reason: 'type-mismatch',
          prompt: `最近一条列表是「${label}」，没有${groupLabel(group)}记录；我不会把这条列表的序号套到${groupLabel(group)}上。请先查看${groupLabel(group)}，或直接说出标题。`,
          phrase,
        }
      }
    }
    return {
      status: 'none',
      reason: 'no-list',
      prompt: group ? `最近没有${groupLabel(group)}列表，请先查询${groupLabel(group)}或提供更具体的标题。` : '还没有可用的记录列表，请先查询或说明具体标题。',
      phrase,
    }
  }
  const items = list.items
  const ordinal = intent.ordinal === 'last' ? items.length : intent.ordinal
  if (ordinal > items.length) {
    return {
      status: 'none',
      reason: 'out-of-range',
      prompt: `最近的「${list.label || groupLabel(group || list.kind)}」只有 ${items.length} 条，找不到第 ${ordinal} 条；请换个序号或直接说明标题。`,
      phrase,
    }
  }
  const item = items[ordinal - 1]
  if (!item) {
    return { status: 'none', reason: 'out-of-range', prompt: '没有找到这一条，请换个序号或直接说明标题。', phrase }
  }
  return {
    status: 'resolved',
    candidate: candidateOf(item),
    phrase,
    listId: list.listId,
    listLabel: list.label,
    ordinal,
    scope: { kind: 'list', listKind: list.kind, label: list.label || groupLabel(group || list.kind) },
  }
}

function resolvePrevious(intent, lists, entities, focus, scopeProjectId, phrase) {
  if (focus) {
    for (let index = lists.length - 1; index >= 0; index -= 1) {
      const items = listItemsForScope(lists[index], scopeProjectId)
      const at = items.findIndex((item) => item.kind === focus.kind && item.id === focus.id)
      if (at > 0) {
        return { status: 'resolved', candidate: candidateOf(items[at - 1]), phrase }
      }
      if (at === 0) {
        return { status: 'none', reason: 'no-previous', prompt: `「${focus.title}」已是最近列表的第一项，没有上一项；请直接说明标题或取消关注后重试。`, phrase }
      }
    }
    const at = entities.findIndex((item) => item.kind === focus.kind && item.id === focus.id)
    if (at > 0) {
      return { status: 'resolved', candidate: candidateOf(entities[at - 1]), phrase }
    }
    const others = entities.filter((item) => !(item.kind === focus.kind && item.id === focus.id))
    if (others.length) return { status: 'resolved', candidate: candidateOf(others[others.length - 1]), phrase }
    return { status: 'none', reason: 'no-previous', prompt: '没有找到上一条记录，请直接说明标题。', phrase }
  }
  const latestList = [...lists].reverse().find((item) => listItemsForScope(item, scopeProjectId).length)
  if (latestList) {
    const items = listItemsForScope(latestList, scopeProjectId)
    const item = intent.type
      ? [...items].filter((row) => matchGroup(row.kind, intent.type)).pop()
      : items[items.length - 1]
    if (item) return { status: 'resolved', candidate: candidateOf(item), phrase }
  }
  if (entities.length) {
    const filtered = intent.type ? entities.filter((item) => matchGroup(item.kind, intent.type)) : entities
    if (filtered.length) return { status: 'resolved', candidate: candidateOf(filtered[filtered.length - 1]), phrase }
  }
  return { status: 'none', reason: 'no-previous', prompt: '最近没有可引用的记录，请先查询或说明具体标题。', phrase }
}

export function resolveReferenceIntent(intent, {
  tracker = emptyTracker(),
  focus = null,
  previous = [],
  projects = [],
  scopeProjectId = null,
} = {}) {
  if (!intent || !intent.detected) return { detected: false }
  const safeTracker = validateTracker(tracker)
  let lists = safeTracker.lists
    .map((list) => ({
      ...list,
      turn: list.turn || 0,
      items: list.items.map((item) => ({ ...item, sourceTurn: list.turn })),
    }))
    .filter((list) => listItemsForScope(list, scopeProjectId).length)
  if (!lists.length && previous.length) {
    const synthesized = buildPreviousList(previous)
    if (synthesized) {
      const items = listItemsForScope(synthesized, scopeProjectId)
      if (items.length) lists = [{ ...synthesized, items }]
    }
  }

  let entities = safeTracker.entities
    .filter((item) => matchesScope(item, scopeProjectId))
    .map((item) => ({ ...item }))
  if (focus && matchesScope(focus, scopeProjectId) && !entities.some((item) => item.kind === focus.kind && item.id === focus.id)) {
    entities = entities.concat([{ ...focus, sourceTurn: safeTracker.turn + 1 }])
  }
  const scopedFocus = focus && matchesScope(focus, scopeProjectId) ? focus : null
  const phrase = intent.phrase || ''

  if (intent.mode === 'ordinal') {
    return {
      detected: true,
      phrase,
      ...resolveOrdinal(intent, lists, projects, scopeProjectId, phrase),
    }
  }
  if (intent.mode === 'previous') {
    return {
      detected: true,
      phrase,
      ...resolvePrevious(intent, lists, entities, scopedFocus, scopeProjectId, phrase),
    }
  }
  if (intent.mode === 'type') {
    if (intent.type === 'project' && scopeProjectId !== null) {
      const scopedProject = projects.find((project) => Number(project.id) === Number(scopeProjectId))
      if (scopedProject) {
        return {
          detected: true,
          phrase,
          status: 'resolved',
          candidate: {
            kind: 'project',
            id: Number(scopedProject.id),
            title: scopedProject.name,
            projectId: Number(scopedProject.id),
            projectName: scopedProject.name,
            sourceTurn: safeTracker.turn + 1,
          },
          scope: { kind: 'scope', label: scopedProject.name },
        }
      }
    }
    const direct = chooseLatestEntity(entities, intent.type, scopedFocus, phrase)
    if (direct) return { detected: true, phrase, ...direct }
    for (let index = lists.length - 1; index >= 0; index -= 1) {
      const matches = listItemsForScope(lists[index], scopeProjectId)
        .filter((item) => matchGroup(item.kind, intent.type))
      if (matches.length === 1) {
        return { detected: true, phrase, status: 'resolved', candidate: candidateOf(matches[0]) }
      }
      if (matches.length > 1) {
        const unique = []
        for (const item of matches) {
          if (!unique.some((row) => row.kind === item.kind && row.id === item.id)) unique.push(item)
        }
        return {
          detected: true,
          phrase,
          status: 'ambiguous',
          candidates: unique.slice(0, 3).map(candidateOf),
          prompt: makePrompt(phrase, unique),
        }
      }
    }
    return {
      detected: true,
      phrase,
      status: 'none',
      reason: 'no-entity',
      prompt: `最近没有提到过${groupLabel(intent.type)}，请先查询${groupLabel(intent.type)}或直接说明标题。`,
    }
  }

  // pronoun without explicit type: focus first, then a unique latest entity/list item
  if (scopedFocus) {
    return { detected: true, phrase, status: 'resolved', candidate: candidateOf(scopedFocus) }
  }
  if (entities.length) {
    const newestTurn = Math.max(...entities.map((item) => item.sourceTurn))
    const newest = entities.filter((item) => item.sourceTurn === newestTurn)
    const unique = []
    for (const item of newest) {
      if (!unique.some((row) => row.kind === item.kind && row.id === item.id)) unique.push(item)
    }
    if (unique.length === 1) {
      return { detected: true, phrase, status: 'resolved', candidate: candidateOf(unique[0]) }
    }
    return {
      detected: true,
      phrase,
      status: 'ambiguous',
      candidates: unique.slice(0, 3).map(candidateOf),
      prompt: makePrompt(phrase, unique),
    }
  }
  for (let index = lists.length - 1; index >= 0; index -= 1) {
    const items = listItemsForScope(lists[index], scopeProjectId)
    if (items.length === 1) {
      return { detected: true, phrase, status: 'resolved', candidate: candidateOf(items[0]) }
    }
    if (items.length > 1) {
      return {
        detected: true,
        phrase,
        status: 'ambiguous',
        candidates: items.slice(0, 3).map(candidateOf),
        prompt: makePrompt(phrase, items),
      }
    }
  }
  return { detected: true, phrase, status: 'none', reason: 'no-candidates' }
}

export function trackerSummary(tracker) {
  const safe = validateTracker(tracker)
  return {
    turn: safe.turn,
    entities: safe.entities.slice(-10).map((item) => ({
      kind: item.kind,
      id: item.id,
      title: item.title,
      projectId: item.projectId,
      projectName: item.projectName,
      sourceTurn: item.sourceTurn,
    })),
    lists: safe.lists.slice(-5).map((list) => ({
      listId: list.listId,
      kind: list.kind,
      label: list.label,
      projectId: list.projectId,
      projectName: list.projectName,
      turn: list.turn,
      items: list.items.slice(0, 8).map((item) => ({
        kind: item.kind,
        id: item.id,
        title: item.title,
        projectId: item.projectId,
        projectName: item.projectName,
      })),
    })),
  }
}
