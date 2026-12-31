import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import type { RouteLocationNormalizedLoaded, Router } from 'vue-router'
import { useProjectStore } from '@/entities/project/store'
import { useTodayStore } from '@/entities/today/store'
import { getToken } from '@/shared/lib/http'
import { workbenchApi } from '@/entities/workbench/api'
import {
  stewardApi,
  stewardErrorMessage,
  type StewardChatPayload,
  type StewardFocusRecord,
  type StewardPreviousResult,
} from '@/features/steward/api'
import type {
  StewardCard,
  StewardChatResponse,
  StewardConfirmResponse,
  StewardDraft,
  StewardDraftState,
  StewardMessage,
  StewardScopeSession,
} from '@/features/steward/types'

const STORAGE_KEY = 'workbench.steward.state.v1'
const WORKSPACE_KEY = 'workspace'

interface PersistedState {
  scopeKey: string
  sessions: Record<string, StewardScopeSession>
  drafts: Record<string, StewardDraftState>
}

function newId(prefix: string): string {
  if (typeof crypto !== 'undefined' && 'randomUUID' in crypto) return `${prefix}-${crypto.randomUUID()}`
  return `${prefix}-${Date.now()}-${Math.random().toString(36).slice(2, 10)}`
}

function clone<T>(value: T): T {
  return JSON.parse(JSON.stringify(value)) as T
}

function loadPersisted(): PersistedState {
  const empty: PersistedState = { scopeKey: WORKSPACE_KEY, sessions: {}, drafts: {} }
  try {
    const raw = sessionStorage.getItem(STORAGE_KEY)
    if (!raw) return empty
    const parsed = JSON.parse(raw) as Partial<PersistedState>
    const sessions: Record<string, StewardScopeSession> = {}
    if (parsed.sessions && typeof parsed.sessions === 'object') {
      for (const [key, session] of Object.entries(parsed.sessions)) {
        if (!session || !Array.isArray(session.messages)) continue
        const messages = session.messages
          .filter((message) => message && (message.role === 'user' || message.role === 'assistant'))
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
    }
    const drafts: Record<string, StewardDraftState> = {}
    if (parsed.drafts && typeof parsed.drafts === 'object') {
      for (const [key, state] of Object.entries(parsed.drafts)) {
        if (!state || !state.draft) continue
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
    }
    const scopeKey = typeof parsed.scopeKey === 'string' && parsed.scopeKey
      ? parsed.scopeKey
      : WORKSPACE_KEY
    return { scopeKey, sessions, drafts }
  } catch {
    return empty
  }
}

function scopeProjectIdOf(scopeKey: string): number | null {
  if (!scopeKey.startsWith('project:')) return null
  const id = Number(scopeKey.slice('project:'.length))
  return Number.isInteger(id) && id > 0 ? id : null
}

function scopeKeyOf(projectId: number | null): string {
  return projectId === null ? WORKSPACE_KEY : `project:${projectId}`
}

function prevResultKinds(cards: StewardCard[]): StewardPreviousResult[] {
  return cards
    .filter((card) => ['issue', 'requirement', 'task', 'standalone'].includes(card.kind))
    .slice(0, 12)
    .map((card) => ({ kind: card.kind as StewardPreviousResult['kind'], id: card.id }))
}

function errorSuggestsOffline(error: unknown): boolean {
  if (!error || typeof error !== 'object') return false
  const candidate = error as { response?: unknown; code?: string }
  return !candidate.response || candidate.code === 'ECONNABORTED' || candidate.code === 'ERR_NETWORK'
}

function routeNumber(value: unknown): number | null {
  const raw = Array.isArray(value) ? value[0] : value
  const id = Number(raw)
  return Number.isInteger(id) && id > 0 ? id : null
}

function focusFromRoute(route: RouteLocationNormalizedLoaded): StewardFocusRecord | null {
  if (route.name === 'issue-detail') {
    const id = routeNumber(route.params.id)
    return id === null ? null : { kind: 'issue', id }
  }
  if (route.name === 'requirements') {
    const id = routeNumber(route.params.taskId)
    return id === null ? null : { kind: 'requirement', id }
  }
  if (route.name === 'task-detail') {
    const id = routeNumber(route.params.taskId)
    return id === null ? null : { kind: 'task', id }
  }
  if (route.name === 'assistant' || route.name === 'tracebot') {
    const id = routeNumber(route.query.issue)
    return id === null ? null : { kind: 'issue', id }
  }
  return null
}

function samePath(a: string, b: string): boolean {
  return a.split('?')[0] === b.split('?')[0]
}

export const useStewardStore = defineStore('steward', () => {
  const initial = loadPersisted()
  const projectStore = useProjectStore()
  const todayStore = useTodayStore()

  const drawerOpen = ref(false)
  const scopeKey = ref(initial.scopeKey)
  const sessions = ref<Record<string, StewardScopeSession>>(initial.sessions)
  const drafts = ref<Record<string, StewardDraftState>>(initial.drafts)
  const gatewayState = ref<'unknown' | 'checking' | 'online' | 'offline'>('unknown')
  const gatewayError = ref('')
  const gatewayModel = ref('')
  const routeScopeNotice = ref('')
  const scopeNotice = ref('')
  const lastRoute = ref('')
  const manualRoute = ref('')
  const currentFullPath = ref('')
  const detectedScope = ref(WORKSPACE_KEY)
  const returnPath = ref<string | null>(null)
  const focusRecord = ref<StewardFocusRecord | null>(null)
  const openedFocus = ref<{ focus: StewardFocusRecord; href: string } | null>(null)
  const refreshing = ref(false)
  let routeSyncSeq = 0
  let healthPromise: Promise<boolean> | null = null

  const scopeProjectId = computed(() => scopeProjectIdOf(scopeKey.value))
  const scopeLabel = computed(() => {
    const id = scopeProjectId.value
    if (id === null) return '整个工作台（含无项目任务）'
    return projectStore.getById(String(id))?.name || (projectStore.loaded ? '项目' : '当前项目')
  })
  const scopeOptions = computed(() => [
    { key: WORKSPACE_KEY, projectId: null, label: '整个工作台（含无项目任务）' },
    ...projectStore.active.map((project) => ({
      key: `project:${project.id}`,
      projectId: Number(project.id),
      label: project.name,
    })),
  ])
  const currentMessages = computed(() => sessions.value[scopeKey.value]?.messages || [])
  const currentDraftState = computed(() => drafts.value[scopeKey.value] || null)
  const blockingDraft = computed(() => {
    const state = currentDraftState.value
    return state && ['pending', 'confirming', 'failed'].includes(state.status) ? state : null
  })

  function persist() {
    try {
      sessionStorage.setItem(STORAGE_KEY, JSON.stringify({
        scopeKey: scopeKey.value,
        sessions: sessions.value,
        drafts: drafts.value,
      }))
    } catch {
      // 本地会话持久化失败不影响本次内存会话
    }
  }

  function ensureSession(key: string): StewardScopeSession {
    if (!sessions.value[key]) sessions.value[key] = { messages: [] }
    return sessions.value[key]
  }

  function updateMessages(key: string, updater: (messages: StewardMessage[]) => void) {
    const session = ensureSession(key)
    updater(session.messages)
    persist()
  }

  function openDrawer() {
    drawerOpen.value = true
    void checkGateway()
  }

  function closeDrawer() {
    drawerOpen.value = false
  }

  async function checkGateway(): Promise<boolean> {
    if (healthPromise) return healthPromise
    healthPromise = (async () => {
      gatewayState.value = 'checking'
      gatewayError.value = ''
      const token = getToken()
      if (!token) {
        gatewayState.value = 'offline'
        gatewayError.value = '登录状态不可用，请重新登录'
        return false
      }
      const controller = new AbortController()
      const timer = window.setTimeout(() => controller.abort(), 8000)
      try {
        const response = await fetch('/api/steward/health', {
          headers: { Authorization: `Bearer ${token}`, Accept: 'application/json' },
          cache: 'no-store',
          signal: controller.signal,
        })
        let body: { code?: number; message?: string; data?: { ready?: boolean; model?: string } } | null = null
        try {
          body = await response.json()
        } catch {
          body = null
        }
        if (!response.ok || !body || body.code !== 0 || !body.data?.ready) {
          if (response.status === 401) throw new Error('登录状态已失效，请重新登录')
          throw new Error(body?.message || '本机工作台助手网关未连接')
        }
        gatewayModel.value = body.data.model || ''
        gatewayState.value = 'online'
        return true
      } catch (error) {
        gatewayState.value = 'offline'
        gatewayError.value = error instanceof Error && error.message
          ? error.message
          : '本机工作台助手网关未连接'
        return false
      } finally {
        window.clearTimeout(timer)
      }
    })()
    try {
      return await healthPromise
    } finally {
      healthPromise = null
    }
  }

  function selectScope(nextKey: string, manual = true): boolean {
    if (blockingDraft.value) {
      scopeNotice.value = '当前范围还有未确认草稿。请先确认或取消草稿，再切换范围。'
      return false
    }
    if (!nextKey || (nextKey !== WORKSPACE_KEY && scopeProjectIdOf(nextKey) === null)) {
      return false
    }
    scopeKey.value = nextKey
    scopeNotice.value = ''
    routeScopeNotice.value = ''
    if (manual && currentFullPath.value) manualRoute.value = currentFullPath.value
    persist()
    return true
  }

  async function detectScope(route: RouteLocationNormalizedLoaded): Promise<string | null> {
    if (route.name === 'steward') return null
    const projectParam = route.params.projectId
    if (projectParam) {
      const id = Number(Array.isArray(projectParam) ? projectParam[0] : projectParam)
      return Number.isInteger(id) && id > 0 ? scopeKeyOf(id) : WORKSPACE_KEY
    }
    if (route.name === 'issue-detail') {
      const id = Number(route.params.id)
      if (Number.isInteger(id) && id > 0) {
        try {
          const detail = await workbenchApi.issue(id)
          if (detail.issue.projectId) return scopeKeyOf(Number(detail.issue.projectId))
        } catch {
          return WORKSPACE_KEY
        }
      }
      return WORKSPACE_KEY
    }
    if (route.name === 'requirements' && route.params.taskId) {
      const id = Number(route.params.taskId)
      if (Number.isInteger(id) && id > 0) {
        try {
          const detail = await workbenchApi.requirementDetail(id)
          if (detail.projectId) return scopeKeyOf(Number(detail.projectId))
        } catch {
          return WORKSPACE_KEY
        }
      }
      return WORKSPACE_KEY
    }
    if ((route.name === 'assistant' || route.name === 'tracebot') && route.query.issue) {
      const issueRaw = Array.isArray(route.query.issue) ? route.query.issue[0] : route.query.issue
      const id = Number(issueRaw)
      if (Number.isInteger(id) && id > 0) {
        try {
          const detail = await workbenchApi.issue(id)
          if (detail.issue.projectId) return scopeKeyOf(Number(detail.issue.projectId))
        } catch {
          return WORKSPACE_KEY
        }
      }
      return WORKSPACE_KEY
    }
    return WORKSPACE_KEY
  }

  async function syncRoute(route: RouteLocationNormalizedLoaded): Promise<void> {
    currentFullPath.value = route.fullPath
    const directFocus = focusFromRoute(route)
    if (route.name === 'steward') {
      focusRecord.value = null
      openedFocus.value = null
    } else if (directFocus) {
      focusRecord.value = directFocus
      openedFocus.value = null
    } else if (openedFocus.value && samePath(route.fullPath, openedFocus.value.href)) {
      focusRecord.value = openedFocus.value.focus
    } else {
      focusRecord.value = null
      openedFocus.value = null
    }
    if (route.fullPath === lastRoute.value) return
    lastRoute.value = route.fullPath
    const seq = ++routeSyncSeq
    try {
      const detected = await detectScope(route)
      if (seq !== routeSyncSeq) return
      if (detected === null) return
      detectedScope.value = detected
      if (route.name === 'steward') return

      if (blockingDraft.value) {
        if (scopeKey.value !== detected) {
          routeScopeNotice.value = `当前页面属于另一范围，但还有未确认草稿。为防写错项目，管家暂时保持「${scopeLabel.value}」范围；请先确认或取消草稿。`
        }
        return
      }

      if (manualRoute.value && manualRoute.value === route.fullPath) return
      manualRoute.value = ''
      if (scopeKey.value !== detected) {
        scopeKey.value = detected
        routeScopeNotice.value = ''
        scopeNotice.value = ''
        persist()
      }
    } finally {
      // routeSyncSeq 防止较慢的旧路由覆盖新路由
    }
  }

  function openPage(router: Router) {
    const current = router.currentRoute.value
    if (current.name !== 'steward') returnPath.value = current.fullPath
    drawerOpen.value = false
    void router.push('/steward')
  }

  function returnFromPage(router: Router) {
    const destination = returnPath.value
    returnPath.value = null
    void router.push(destination && destination !== '/steward' ? destination : '/')
  }

  function buildHistory(messages: StewardMessage[]): { role: 'user' | 'assistant'; text: string }[] {
    return messages
      .filter((message) => message.status !== 'loading')
      .slice(-6)
      .map((message) => ({
        role: message.role,
        text: (message.role === 'assistant' ? message.response?.reply || message.text : message.text).slice(0, 500),
      }))
      .filter((item) => item.text.trim())
  }

  function lastResultRefs(messages: StewardMessage[]): StewardPreviousResult[] {
    for (let index = messages.length - 1; index >= 0; index--) {
      const response = messages[index].response
      if (!response) continue
      const refs = prevResultKinds(response.cards)
      if (refs.length) return refs
    }
    return []
  }

  function activeDraftForModel(key: string): StewardChatPayload['activeDraft'] {
    const state = drafts.value[key]
    if (!state || state.status !== 'pending') return null
    const draft = state.draft
    return {
      draftId: draft.draftId,
      kind: draft.kind,
      title: draft.title,
      details: draft.details,
      projectId: draft.projectId,
      related: draft.related ? { kind: draft.related.kind, id: draft.related.id } : null,
      dueDate: draft.dueDate,
      category: draft.category,
    }
  }

  async function runChat(
    text: string,
    key: string,
    options: { pushUser: boolean; replaceAssistantId?: string },
  ): Promise<boolean> {
    const messages = ensureSession(key).messages
    const previousResults = lastResultRefs(messages)
    const history = buildHistory(messages)
    const activeDraft = activeDraftForModel(key)
    const projectId = scopeProjectIdOf(key)
    const assistantId = options.replaceAssistantId || newId('assistant')
    if (options.pushUser) {
      messages.push({
        id: newId('user'),
        role: 'user',
        text,
        createdAt: new Date().toISOString(),
        status: 'ok',
      })
    }
    const updateAssistant = (patch: Partial<StewardMessage>) => {
      const target = messages.find((message) => message.id === assistantId)
      if (target) Object.assign(target, patch)
      else messages.push({
        id: assistantId,
        role: 'assistant',
        text: '',
        createdAt: new Date().toISOString(),
        status: 'loading',
        ...patch,
      })
      persist()
    }
    updateAssistant({ status: 'loading', text: '', error: undefined, response: undefined, retryText: text })
    try {
      const response = await stewardApi.chat({
        input: text,
        scope: { projectId },
        history,
        previousResults,
        focusRecord: focusRecord.value,
        activeDraft,
      })
      updateAssistant({
        status: 'ok',
        text: response.reply,
        response,
        error: undefined,
        retryText: undefined,
      })
      if (key === scopeKey.value) gatewayState.value = 'online'
      if (response.draft) {
        drafts.value[key] = {
          draft: clone(response.draft),
          status: 'pending',
          attempted: false,
        }
      } else if (response.mode === 'draft_cancelled') {
        const existing = drafts.value[key]
        if (existing) {
          drafts.value[key] = { ...existing, status: 'cancelled', error: undefined }
        }
      }
      persist()
      return true
    } catch (error) {
      const message = stewardErrorMessage(error)
      updateAssistant({
        status: 'error',
        text: '',
        error: message,
        retryText: text,
      })
      if (errorSuggestsOffline(error) && key === scopeKey.value) {
        gatewayState.value = 'offline'
        gatewayError.value = message
      }
      return false
    }
  }

  async function send(text: string): Promise<boolean> {
    const input = text.trim()
    if (!input) return false
    if (gatewayState.value === 'offline') {
      scopeNotice.value = '工作台助手网关未连接，请先重试连接。'
      return false
    }
    if (gatewayState.value === 'unknown') {
      const ready = await checkGateway()
      if (!ready) {
        scopeNotice.value = gatewayError.value || '工作台助手网关未连接，请先重试连接。'
        return false
      }
    }
    const key = scopeKey.value
    const messages = ensureSession(key).messages
    if (messages.some((message) => message.status === 'loading')) return false
    return runChat(input, key, { pushUser: true })
  }

  async function retryMessage(messageId: string): Promise<void> {
    const key = scopeKey.value
    const messages = ensureSession(key).messages
    const target = messages.find((message) => message.id === messageId)
    if (!target || target.role !== 'assistant' || target.status !== 'error' || !target.retryText) return
    if (messages.some((message) => message.status === 'loading')) return
    if (gatewayState.value === 'offline') {
      const ready = await checkGateway()
      if (!ready) {
        target.error = gatewayError.value || target.error
        persist()
        return
      }
    }
    await runChat(target.retryText, key, { pushUser: false, replaceAssistantId: target.id })
  }

  function newConversation(): boolean {
    if (blockingDraft.value) {
      scopeNotice.value = '当前范围还有未确认草稿。请先确认或取消草稿，再开始新对话。'
      return false
    }
    sessions.value[scopeKey.value] = { messages: [] }
    const draftState = drafts.value[scopeKey.value]
    if (draftState && ['confirmed', 'cancelled'].includes(draftState.status)) {
      delete drafts.value[scopeKey.value]
    }
    scopeNotice.value = ''
    persist()
    return true
  }

  function dismissDraft() {
    const state = currentDraftState.value
    if (!state || !['confirmed', 'cancelled'].includes(state.status)) return
    delete drafts.value[scopeKey.value]
    persist()
  }

  function updateDraftLocal(patch: Partial<Pick<StewardDraft, 'title' | 'details' | 'projectId' | 'projectName' | 'related' | 'dueDate' | 'category'>>): void {
    const state = currentDraftState.value
    if (!state || state.status !== 'pending') return
    state.draft = { ...state.draft, ...patch }
    persist()
  }

  function cancelDraft() {
    const state = currentDraftState.value
    if (!state || !['pending', 'failed'].includes(state.status)) return
    drafts.value[scopeKey.value] = {
      ...state,
      status: 'cancelled',
      error: undefined,
    }
    scopeNotice.value = ''
    persist()
  }

  async function refreshBusinessData(): Promise<void> {
    refreshing.value = true
    try {
      window.dispatchEvent(new CustomEvent('workbench:steward-changed'))
      await Promise.allSettled([
        todayStore.refresh(),
        projectStore.load(true),
      ])
    } finally {
      refreshing.value = false
    }
  }

  async function confirmDraft(chatInput?: string): Promise<boolean> {
    const state = currentDraftState.value
    if (!state || !['pending', 'failed'].includes(state.status)) return false
    const key = scopeKey.value
    const snapshot = clone(state.draft)
    const payload = {
      draftId: snapshot.draftId,
      scope: { projectId: scopeProjectIdOf(key) },
      draft: {
        kind: snapshot.kind,
        title: snapshot.title.trim(),
        details: snapshot.details?.trim() || null,
        projectId: snapshot.projectId,
        related: snapshot.related ? { kind: snapshot.related.kind, id: snapshot.related.id } : null,
        dueDate: snapshot.dueDate,
        category: snapshot.category,
      },
    }
    if (!payload.draft.title) {
      drafts.value[key] = { ...state, status: 'failed', error: '标题不能为空，请修改草稿后再提交。' }
      persist()
      return false
    }
    drafts.value[key] = { ...state, status: 'confirming', attempted: true, error: undefined }
    if (chatInput) {
      const session = ensureSession(key)
      session.messages.push({
        id: newId('user'),
        role: 'user',
        text: chatInput,
        createdAt: new Date().toISOString(),
        status: 'ok',
      })
    }
    persist()
    try {
      const result: StewardConfirmResponse = await stewardApi.confirm(payload)
      drafts.value[key] = {
        draft: snapshot,
        status: 'confirmed',
        attempted: true,
        result,
      }
      persist()
      if (key === scopeKey.value) {
        routeScopeNotice.value = ''
        scopeNotice.value = ''
        const session = ensureSession(key)
        const messageId = newId('assistant')
        session.messages.push({
          id: messageId,
          role: 'assistant',
          text: result.message,
          createdAt: new Date().toISOString(),
          status: 'ok',
          response: {
            mode: 'reply',
            reply: result.message,
            scope: {
              kind: scopeProjectIdOf(key) === null ? 'workspace' : 'project',
              projectId: scopeProjectIdOf(key),
              label: scopeLabel.value,
            },
            cards: [result.record],
            counts: [{ label: result.duplicate ? '未重复写入' : '已写入', value: 1 }],
            sources: [],
            draft: null,
          },
        })
        persist()
        await refreshBusinessData()
      }
      return true
    } catch (error) {
      const message = stewardErrorMessage(error)
      drafts.value[key] = {
        ...state,
        status: 'failed',
        attempted: true,
        error: message,
      }
      persist()
      if (errorSuggestsOffline(error) && key === scopeKey.value) {
        gatewayState.value = 'offline'
        gatewayError.value = message
      }
      return false
    }
  }

  function navigate(router: Router, href: string, record?: { kind: string; id: number }) {
    if (!href.startsWith('/') || href.startsWith('//')) return
    if (record && ['issue', 'requirement', 'task', 'standalone'].includes(record.kind)
      && Number.isInteger(record.id) && record.id > 0) {
      const focus = { kind: record.kind as StewardFocusRecord['kind'], id: record.id }
      focusRecord.value = focus
      openedFocus.value = { focus, href }
    } else {
      focusRecord.value = null
      openedFocus.value = null
    }
    drawerOpen.value = false
    void router.push(href)
  }

  return {
    drawerOpen,
    scopeKey,
    scopeProjectId,
    scopeLabel,
    scopeOptions,
    currentMessages,
    currentDraftState,
    blockingDraft,
    gatewayState,
    gatewayError,
    gatewayModel,
    routeScopeNotice,
    scopeNotice,
    returnPath,
    refreshing,
    openDrawer,
    closeDrawer,
    checkGateway,
    selectScope,
    syncRoute,
    openPage,
    returnFromPage,
    send,
    retryMessage,
    newConversation,
    dismissDraft,
    updateDraftLocal,
    cancelDraft,
    confirmDraft,
    navigate,
  }
})
