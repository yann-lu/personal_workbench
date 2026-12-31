import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import type { RouteLocationNormalizedLoaded, Router } from 'vue-router'
import { useProjectStore } from '@/entities/project/store'
import { useTodayStore } from '@/entities/today/store'
import { getToken } from '@/shared/lib/http'
import { workbenchApi } from '@/entities/workbench/api'
import {
  CLOUD_MODEL_UNCONFIGURED_MESSAGE,
  stewardApi,
  stewardErrorMessage,
  type StewardChatPayload,
  type StewardFocusRecord,
  type StewardPreviousResult,
} from '@/features/steward/api'
import {
  isPublicHttpOrigin,
  PUBLIC_HTTP_ASSISTANT_NOTICE,
} from '@/features/assistant/entry-access'
import {
  appendTrackerRecords,
  emptyStewardTracker,
  focusBelongsToScope,
  isContextNeutralRoute,
  latestTrackerPreviousRefs,
  loadStewardPersisted,
  normalizeFocusContext,
  normalizeStewardTracker,
  STEWARD_STORAGE_KEY,
  WORKSPACE_KEY,
} from '@/features/steward/context-state'
import type {
  StewardCard,
  StewardChatResponse,
  StewardConfirmResponse,
  StewardDraft,
  StewardDraftState,
  StewardFocusContext,
  StewardMessage,
  StewardScopeSession,
  StewardTracker,
  StewardTrackedListItem,
} from '@/features/steward/types'

function newId(prefix: string): string {
  if (typeof crypto !== 'undefined' && 'randomUUID' in crypto) return `${prefix}-${crypto.randomUUID()}`
  return `${prefix}-${Date.now()}-${Math.random().toString(36).slice(2, 10)}`
}

function clone<T>(value: T): T {
  return JSON.parse(JSON.stringify(value)) as T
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

function trackedItemFromCard(card: StewardCard, projectName?: string | null): StewardTrackedListItem {
  return {
    kind: card.kind,
    id: card.id,
    title: card.title.slice(0, 60),
    projectId: card.projectId ?? null,
    projectName: projectName || null,
  }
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

interface RouteContext {
  detected: string | null
  focus: StewardFocusContext | null
  clearFocus: boolean
}

export const useStewardStore = defineStore('steward', () => {
  const initial = loadStewardPersisted(sessionStorage.getItem(STEWARD_STORAGE_KEY))
  const projectStore = useProjectStore()
  const todayStore = useTodayStore()

  const drawerOpen = ref(false)
  const scopeKey = ref(initial.scopeKey)
  const sessions = ref<Record<string, StewardScopeSession>>(initial.sessions)
  const drafts = ref<Record<string, StewardDraftState>>(initial.drafts)
  const trackers = ref<Record<string, StewardTracker>>(initial.trackers)
  const gatewayState = ref<'unknown' | 'checking' | 'online' | 'offline'>('unknown')
  const gatewayError = ref('')
  const gatewayModel = ref('')
  const gatewayMode = ref('')
  const gatewayUnconfigured = ref(false)
  const handoffNotice = ref('')
  const routeScopeNotice = ref('')
  const scopeNotice = ref('')
  const lastRoute = ref('')
  const manualRoute = ref('')
  const currentFullPath = ref('')
  const detectedScope = ref(WORKSPACE_KEY)
  const returnPath = ref<string | null>(null)
  const focusContext = ref<StewardFocusContext | null>(initial.focus)
  const refreshing = ref(false)
  let routeSyncSeq = 0
  let healthPromise: Promise<boolean> | null = null

  const scopeProjectId = computed(() => scopeProjectIdOf(scopeKey.value))
  const focusRecord = computed<StewardFocusRecord | null>(() => {
    const focus = focusContext.value
    if (!focus || !['issue', 'requirement', 'task', 'standalone'].includes(focus.kind)) return null
    return { kind: focus.kind as StewardFocusRecord['kind'], id: focus.id }
  })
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
      sessionStorage.setItem(STEWARD_STORAGE_KEY, JSON.stringify({
        scopeKey: scopeKey.value,
        sessions: sessions.value,
        drafts: drafts.value,
        trackers: trackers.value,
        focus: focusContext.value,
      }))
    } catch {
      // 本地会话持久化失败不影响本次内存会话
    }
  }

  function ensureSession(key: string): StewardScopeSession {
    if (!sessions.value[key]) sessions.value[key] = { messages: [] }
    return sessions.value[key]
  }

  function ensureTracker(key: string): StewardTracker {
    if (!trackers.value[key]) trackers.value[key] = emptyStewardTracker()
    return trackers.value[key]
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
      gatewayMode.value = ''
      gatewayUnconfigured.value = false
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
        let body: {
          code?: number
          message?: string
          data?: {
            ready?: boolean
            configured?: boolean
            model?: string
            mode?: string
            message?: string
          }
        } | null = null
        try {
          body = await response.json()
        } catch {
          body = null
        }
        if (!response.ok || !body || body.code !== 0 || !body.data) {
          if (response.status === 401) throw new Error('登录状态已失效，请重新登录')
          throw new Error(body?.message || '本机工作台助手网关未连接')
        }
        gatewayModel.value = body.data.model || ''
        gatewayMode.value = body.data.mode || ''
        if (body.data.configured === false || body.data.ready === false) {
          gatewayUnconfigured.value = body.data.configured === false
          gatewayState.value = 'offline'
          gatewayError.value = body.data.message
            || (gatewayUnconfigured.value ? CLOUD_MODEL_UNCONFIGURED_MESSAGE : '工作台助手网关未连接')
          return false
        }
        gatewayState.value = 'online'
        return true
      } catch (error) {
        gatewayMode.value = ''
        gatewayUnconfigured.value = false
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
    const previousKey = scopeKey.value
    scopeKey.value = nextKey
    if (previousKey !== nextKey && !focusBelongsToScope(focusContext.value, scopeProjectIdOf(nextKey))) {
      focusContext.value = null
    }
    scopeNotice.value = ''
    routeScopeNotice.value = ''
    if (manual && currentFullPath.value) manualRoute.value = currentFullPath.value
    persist()
    return true
  }

  function projectNameOf(projectId: number | null): string | null {
    if (projectId === null) return null
    return projectStore.getById(String(projectId))?.name || null
  }

  async function resolveRouteContext(route: RouteLocationNormalizedLoaded): Promise<RouteContext> {
    const projectParam = route.params.projectId
    if (projectParam) {
      const id = Number(Array.isArray(projectParam) ? projectParam[0] : projectParam)
      if (!Number.isInteger(id) || id <= 0) return { detected: null, focus: null, clearFocus: false }
      if (route.name === 'task-detail') {
        const taskId = routeNumber(route.params.taskId)
        if (taskId === null) return { detected: scopeKeyOf(id), focus: null, clearFocus: true }
        const sameFocus = focusContext.value?.kind === 'task' && focusContext.value.id === taskId
        return {
          detected: scopeKeyOf(id),
          focus: sameFocus
            ? focusContext.value
            : {
                kind: 'task',
                id: taskId,
                title: `任务 #${taskId}`,
                href: route.fullPath,
                projectId: id,
                projectName: projectNameOf(id),
              },
          clearFocus: false,
        }
      }
      return { detected: scopeKeyOf(id), focus: null, clearFocus: true }
    }
    if (route.name === 'issue-detail') {
      const id = routeNumber(route.params.id)
      if (id === null) return { detected: null, focus: null, clearFocus: false }
      try {
        const detail = await workbenchApi.issue(id)
        const projectId = detail.issue.projectId == null ? null : Number(detail.issue.projectId)
        return {
          detected: scopeKeyOf(projectId),
          focus: {
            kind: 'issue',
            id,
            title: detail.issue.title,
            status: detail.issue.status || null,
            href: `/issues/${id}`,
            projectId,
            projectName: projectNameOf(projectId),
          },
          clearFocus: false,
        }
      } catch {
        return { detected: null, focus: null, clearFocus: false }
      }
    }
    if (route.name === 'requirements' && route.params.taskId) {
      const id = routeNumber(route.params.taskId)
      if (id === null) return { detected: null, focus: null, clearFocus: false }
      try {
        const detail = await workbenchApi.requirementDetail(id)
        const projectId = detail.projectId == null ? null : Number(detail.projectId)
        return {
          detected: scopeKeyOf(projectId),
          focus: {
            kind: 'requirement',
            id,
            title: detail.title,
            status: detail.statusName || null,
            href: `/requirements/${id}`,
            projectId,
            projectName: projectNameOf(projectId),
          },
          clearFocus: false,
        }
      } catch {
        return { detected: null, focus: null, clearFocus: false }
      }
    }
    if ((route.name === 'assistant' || route.name === 'tracebot') && route.query.issue) {
      const id = routeNumber(route.query.issue)
      if (id === null) return { detected: null, focus: null, clearFocus: false }
      try {
        const detail = await workbenchApi.issue(id)
        const projectId = detail.issue.projectId == null ? null : Number(detail.issue.projectId)
        return {
          detected: scopeKeyOf(projectId),
          focus: {
            kind: 'issue',
            id,
            title: detail.issue.title,
            status: detail.issue.status || null,
            href: `/assistant?issue=${id}`,
            projectId,
            projectName: projectNameOf(projectId),
          },
          clearFocus: false,
        }
      } catch {
        return { detected: null, focus: null, clearFocus: false }
      }
    }
    return { detected: null, focus: null, clearFocus: false }
  }

  async function syncRoute(route: RouteLocationNormalizedLoaded): Promise<void> {
    currentFullPath.value = route.fullPath
    if (route.fullPath === lastRoute.value) return
    lastRoute.value = route.fullPath
    const seq = ++routeSyncSeq
    try {
      if (isContextNeutralRoute(route.name)) return
      const context = await resolveRouteContext(route)
      if (seq !== routeSyncSeq) return
      if (context.detected === null && !context.focus && !context.clearFocus) return
      if (
        context.detected !== null
        && blockingDraft.value
        && scopeKey.value !== context.detected
      ) {
        routeScopeNotice.value = `当前页面属于另一范围，但还有未确认草稿。为防写错项目，管家暂时保持「${scopeLabel.value}」范围；请先确认或取消草稿。`
        return
      }
      if (context.detected !== null) detectedScope.value = context.detected
      const keepManualScope = Boolean(manualRoute.value && manualRoute.value === route.fullPath)
      if (keepManualScope) {
        manualRoute.value = ''
      } else if (context.detected !== null && scopeKey.value !== context.detected) {
        scopeKey.value = context.detected
        routeScopeNotice.value = ''
        scopeNotice.value = ''
      }
      if (context.clearFocus) {
        focusContext.value = null
      }
      if (context.focus && focusBelongsToScope(context.focus, scopeProjectId.value)) {
        focusContext.value = context.focus
      } else if (context.focus && !focusBelongsToScope(context.focus, scopeProjectId.value)) {
        focusContext.value = null
      }
      persist()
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
    const trackerSnapshot = normalizeStewardTracker(ensureTracker(key))
    const trackerRefs = latestTrackerPreviousRefs(trackerSnapshot)
    const previousResults = trackerRefs.length ? trackerRefs : lastResultRefs(messages)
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
        focusRecord: key === scopeKey.value ? focusRecord.value : null,
        tracker: trackerSnapshot,
        activeDraft,
      })
      trackers.value[key] = response.tracker
        ? normalizeStewardTracker(response.tracker)
        : appendTrackerRecords(trackerSnapshot, (response.cards || []).map((card) => (
            trackedItemFromCard(card, card.projectId == null
              ? null
              : projectStore.getById(String(card.projectId))?.name || null)
          )))
      if (key === scopeKey.value && response.focus !== undefined) {
        const nextFocus = normalizeFocusContext(response.focus)
        focusContext.value = nextFocus && focusBelongsToScope(nextFocus, projectId)
          ? nextFocus
          : null
      }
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
    trackers.value[scopeKey.value] = emptyStewardTracker()
    focusContext.value = null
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
      const confirmedItems = [result.record, ...result.links]
        .filter((item) => ['issue', 'requirement', 'task', 'standalone', 'project'].includes(item.kind))
        .map((item) => {
          const withProject = item as StewardCard & { projectId?: number | null }
          const projectId = withProject.projectId !== undefined
            ? withProject.projectId
            : (item.kind === 'standalone' ? null : scopeProjectIdOf(key))
          return trackedItemFromCard(
            { ...withProject, projectId },
            projectId == null ? null : projectStore.getById(String(projectId))?.name || null,
          )
        })
      trackers.value[key] = appendTrackerRecords(ensureTracker(key), confirmedItems)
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

  function clearFocus() {
    focusContext.value = null
    persist()
  }

  function navigate(router: Router, href: string, record?: {
    kind: string
    id: number
    title?: string
    status?: string | null
    projectId?: number | null
    projectName?: string | null
  }) {
    if (!href.startsWith('/') || href.startsWith('//')) return
    if (record && ['issue', 'requirement', 'task', 'standalone'].includes(record.kind)
      && Number.isInteger(record.id) && record.id > 0) {
      const projectId = record.projectId !== undefined
        ? record.projectId
        : (record.kind === 'standalone' ? null : scopeProjectId.value)
      focusContext.value = {
        kind: record.kind as StewardFocusContext['kind'],
        id: record.id,
        title: record.title || `${record.kind} #${record.id}`,
        status: record.status || null,
        href,
        projectId,
        projectName: record.projectName
          || (projectId == null ? null : projectNameOf(projectId)),
      }
      persist()
    }
    drawerOpen.value = false
    void router.push(href)
  }

  function handoffIssue(router: Router, issueId: number): boolean {
    if (isPublicHttpOrigin()) {
      handoffNotice.value = PUBLIC_HTTP_ASSISTANT_NOTICE
      return false
    }
    handoffNotice.value = ''
    navigate(router, `/assistant?issue=${issueId}`)
    return true
  }

  function clearHandoffNotice() {
    handoffNotice.value = ''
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
    gatewayMode,
    gatewayUnconfigured,
    handoffNotice,
    routeScopeNotice,
    scopeNotice,
    returnPath,
    refreshing,
    focusContext,
    focusRecord,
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
    clearFocus,
    navigate,
    handoffIssue,
    clearHandoffNotice,
  }
})
