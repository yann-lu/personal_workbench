<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import axios from 'axios'
import {
  ArrowRight,
  Check,
  CheckCircle2,
  Clipboard,
  History,
  ImagePlus,
  Loader2,
  MessageSquarePlus,
  RefreshCw,
  Send,
  Settings2,
  ShieldCheck,
  Sparkles,
  Square,
  TriangleAlert,
  Wrench,
  X,
} from 'lucide-vue-next'
import {
  workbenchApi,
  type IssueDetail,
  type TraceBotBackfillInput,
  type TraceBotPreview,
} from '@/entities/workbench/api'
import { useToastStore } from '@/shared/ui/toast-store'
import Dialog from '@/shared/ui/Dialog.vue'
import { renderMarkdown } from '@/shared/lib/markdown'
import { parseTraceBotEntry } from '@/shared/lib/tracebot-entry'
import {
  LOCAL_ASSISTANT_ENTRY_URL,
  isPublicHttpOrigin,
  PUBLIC_HTTP_ASSISTANT_NOTICE,
} from '@/features/assistant/entry-access'
import {
  AssistantHttpError,
  DEFAULT_LOCAL_ASSISTANT_URL,
  assistantFallbackBase,
  assistantDisplayUrl,
  cancelAgent,
  formatDuration,
  formatToolValue,
  getEffectiveConfig,
  getMcpServers,
  getModels,
  getSessionMessages,
  getSkills,
  listSessions,
  mapDoneMessages,
  mapHistoryMessages,
  newAssistantItemId,
  normalizeAssistantRootEntry,
  readAssistantLocalEntry,
  saveAssistantLocalEntry,
  shouldFallbackToDefaultAssistant,
  splitThink,
  streamAssistantMessage,
  toolStatusLabel,
  truncateDisplay,
  type AssistantImage,
  type AssistantMessageItem,
  type AssistantStreamEvent,
  type TraceBotEffectiveConfig,
  type TraceBotMcpServer,
  type TraceBotModel,
  type TraceBotSession,
  type TraceBotSkill,
} from '@/features/assistant/tracebot-client'

const AGENT_STORAGE_KEY = 'workbench.assistant.agentId.v1'
const SESSION_STORAGE_KEY = 'workbench.assistant.sessionId.v1'
const MAX_IMAGES = 4
const MAX_IMAGE_BYTES = 5 * 1024 * 1024

interface PendingImage extends AssistantImage {
  id: string
}

interface RetryPayload {
  message: string
  images: AssistantImage[]
}

const route = useRoute()
const router = useRouter()
const toastStore = useToastStore()
const publicHttpEntry = isPublicHttpOrigin()

const issueId = computed(() => {
  const raw = route.query.issue
  const value = Array.isArray(raw) ? raw[0] : raw
  const parsed = Number(value)
  return Number.isInteger(parsed) && parsed > 0 ? parsed : null
})

const issueDetail = ref<IssueDetail | null>(null)
const issuePreview = ref<TraceBotPreview | null>(null)
const issueLoading = ref(false)
const issueError = ref('')
let issueSequence = 0

const connection = ref<'checking' | 'online' | 'offline'>('checking')
const connectionError = ref('')
const displayUrl = ref(publicHttpEntry ? '' : assistantDisplayUrl())
const effectiveConfig = ref<TraceBotEffectiveConfig | null>(null)
const models = ref<TraceBotModel[]>([])
const skills = ref<TraceBotSkill[]>([])
const mcpServers = ref<TraceBotMcpServer[]>([])
let connectionSequence = 0

const messages = ref<AssistantMessageItem[]>([])
const composerText = ref('')
const composerError = ref('')
const streamNotice = ref('')
const pendingImages = ref<PendingImage[]>([])
const isStreaming = ref(false)
const chatLoading = ref(false)
const messageScroll = ref<HTMLElement | null>(null)
const composerInput = ref<HTMLTextAreaElement | null>(null)
const fileInput = ref<HTMLInputElement | null>(null)
const retryPayload = ref<RetryPayload | null>(null)
const agentId = ref(loadAgentId())
const sessionId = ref<string | null>(loadSessionId())
let activeController: AbortController | null = null
let cancelRequested = false
let sendSequence = 0
let scrollFrame = 0
let restoredSessionId: string | null = null

const historyOpen = ref(false)
const historyLoading = ref(false)
const historyError = ref('')
const sessions = ref<TraceBotSession[]>([])
let historySequence = 0

const connectionDialogOpen = ref(false)
const entryDraft = ref('')
const entryError = ref('')

const contextDialogOpen = ref(false)
const summaryDraft = ref('')
const summaryOriginal = ref('')
const contextError = ref('')

const backfillOpen = ref(false)
const conclusion = ref('')
const sessionRef = ref('')
const targetStatus = ref<'investigating' | 'review' | 'resolved'>('review')
const rootCause = ref('')
const reviewAction = ref('')
const confirmed = ref(false)
const submittingBackfill = ref(false)
const backfillError = ref('')
const duplicateNotice = ref(false)
let pendingKey = ''

const statusOptions = [
  { value: 'review' as const, label: '待跟进' },
  { value: 'investigating' as const, label: '排查中' },
  { value: 'resolved' as const, label: '已解决' },
]

const statusLabels: Record<string, string> = {
  investigating: '排查中',
  review: '待跟进',
  resolved: '已解决',
}

const isOnline = computed(() => connection.value === 'online')
const isChecking = computed(() => connection.value === 'checking')
const connectionLabel = computed(() => {
  if (publicHttpEntry) return '请用本机入口'
  if (connection.value === 'online') return '本机已连接'
  if (connection.value === 'checking') return '正在连接'
  return '未连接'
})

const activeModel = computed<TraceBotModel | null>(() => {
  const enabled = models.value.filter((model) => model.enabled !== false)
  return enabled.find((model) => model.active) || enabled[0] || models.value[0] || null
})
const modelLabel = computed(() => {
  if (connection.value !== 'online') return '等待连接'
  const model = activeModel.value
  if (!model) return '未配置模型'
  return model.displayName || model.modelCode || model.channelCode || '默认模型'
})
const modelDetail = computed(() => {
  const model = activeModel.value
  if (!model) return ''
  return [model.providerCode, model.modelCode].filter(Boolean).join(' · ')
})

function enabledFlag(value: unknown): boolean | null {
  if (value == null) return null
  if (typeof value === 'boolean') return value
  const lowered = String(value).trim().toLowerCase()
  if (lowered === 'true' || lowered === '1') return true
  if (lowered === 'false' || lowered === '0') return false
  return null
}

const skillsEnabled = computed(() => {
  const flag = enabledFlag(effectiveConfig.value?.extensions?.skills?.enabled)
  return flag !== false
})
const mcpEnabled = computed(() => {
  const flag = enabledFlag(effectiveConfig.value?.extensions?.mcp?.enabled)
  return flag !== false
})
const enabledSkillsCount = computed(() => skills.value.filter((item) => item.enabled !== false).length)
const mcpCount = computed(() => mcpServers.value.length)
const toolsLabel = computed(() => {
  const tools = effectiveConfig.value?.agent?.tools
  if (String(tools?.deny || '').trim() === '*') return '工具已禁用'
  if (String(tools?.allowed || '').trim()) return '按本机策略'
  if (String(tools?.allowed || '').trim() === '' && tools?.allowed != null) return '工具受限'
  return '默认策略'
})

const currentIssue = computed(() => issueDetail.value?.issue || null)
const currentStatusLabel = computed(() => {
  const status = currentIssue.value?.status || ''
  return statusLabels[status] || status
})
const hasMessages = computed(() => messages.value.length > 0)
const hasLatestReply = computed(() =>
  messages.value.some(
    (item) => item.role === 'assistant' && item.content.trim() && !item.streaming && !item.error,
  ),
)
const canSend = computed(
  () => isOnline.value && !isStreaming.value && composerText.value.trim().length > 0,
)
const canSubmitBackfill = computed(
  () =>
    confirmed.value
    && conclusion.value.trim().length > 0
    && !submittingBackfill.value
    && Boolean(issueId.value),
)
const redactionLabel = computed(() => issuePreview.value?.redactions?.join(' / ') || '')

function asRecord(value: unknown): Record<string, unknown> | null {
  return value && typeof value === 'object' && !Array.isArray(value)
    ? (value as Record<string, unknown>)
    : null
}

function asString(value: unknown): string {
  return typeof value === 'string' ? value : ''
}

function normalizeStatus(status: string | null | undefined): 'investigating' | 'review' | 'resolved' {
  if (status === 'resolved' || status === 'review') return status
  return 'investigating'
}

function generateAgentId(): string {
  const now = new Date()
  const stamp =
    now.getFullYear().toString()
    + String(now.getMonth() + 1).padStart(2, '0')
    + String(now.getDate()).padStart(2, '0')
    + '-'
    + String(now.getHours()).padStart(2, '0')
    + String(now.getMinutes()).padStart(2, '0')
    + String(now.getSeconds()).padStart(2, '0')
  return `tracebot-pwb-${stamp}-${Math.random().toString(36).slice(2, 7)}`
}

function generateKey(): string {
  if (typeof crypto !== 'undefined' && 'randomUUID' in crypto) return crypto.randomUUID()
  return `trace-${Date.now()}-${Math.random().toString(16).slice(2, 12)}`
}

function loadAgentId(): string {
  try {
    const saved = localStorage.getItem(AGENT_STORAGE_KEY)
    if (saved && saved.trim()) return saved.trim()
  } catch {
    // 浏览器禁用存储时仅保留当前页面会话。
  }
  const created = generateAgentId()
  try {
    localStorage.setItem(AGENT_STORAGE_KEY, created)
  } catch {
    // 同上。
  }
  return created
}

function loadSessionId(): string | null {
  try {
    const saved = localStorage.getItem(SESSION_STORAGE_KEY)
    return saved && saved.trim() ? saved.trim() : null
  } catch {
    return null
  }
}

function persistSessionState(): void {
  try {
    localStorage.setItem(AGENT_STORAGE_KEY, agentId.value)
    if (sessionId.value) localStorage.setItem(SESSION_STORAGE_KEY, sessionId.value)
    else localStorage.removeItem(SESSION_STORAGE_KEY)
  } catch {
    // 存储不可用时不影响当前会话。
  }
}

function pendingStorageKey(): string {
  return `workbench.tracebot.pending.${issueId.value}`
}

function loadOrCreatePendingKey(): string {
  if (!issueId.value) return generateKey()
  try {
    const existing = sessionStorage.getItem(pendingStorageKey())
    if (existing) return existing
    const created = generateKey()
    sessionStorage.setItem(pendingStorageKey(), created)
    return created
  } catch {
    return generateKey()
  }
}

function clearPendingKey(): void {
  if (!issueId.value) return
  try {
    sessionStorage.removeItem(pendingStorageKey())
  } catch {
    // 无存储权限时只保留内存中的键。
  }
}

function errorMessage(error: unknown, fallback: string): string {
  if (axios.isAxiosError(error)) {
    const data = error.response?.data as { message?: string; info?: string } | undefined
    if (data?.message) return data.message
    if (data?.info) return data.info
    if (!error.response) return '网络异常，工作台服务暂时不可达，输入已保留'
  }
  if (error instanceof AssistantHttpError) {
    if (error.status === 401) return `本机排查助手要求认证：${error.message}`
    return error.message
  }
  if (error instanceof Error && error.message) return error.message
  return fallback
}

function formatTime(value: string | null | undefined): string {
  if (!value) return ''
  const time = new Date(value)
  if (Number.isNaN(time.getTime())) return ''
  return new Intl.DateTimeFormat('zh-CN', {
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  }).format(time)
}

function renderAssistantMarkdown(source: string): string {
  return renderMarkdown(source)
    .replace(/<img\b[^>]*>/gi, '<span class="asst-md-omitted">[图片未自动加载]</span>')
    .replace(/<a\b[^>]*>([\s\S]*?)<\/a>/gi, '<span class="asst-md-link">$1</span>')
}

function queueScroll(): void {
  if (scrollFrame) return
  scrollFrame = requestAnimationFrame(() => {
    scrollFrame = 0
    const element = messageScroll.value
    if (element) element.scrollTop = element.scrollHeight
  })
}

function focusComposer(): void {
  void nextTick(() => {
    composerInput.value?.focus()
  })
}

function resizeComposer(): void {
  const element = composerInput.value
  if (!element) return
  element.style.height = 'auto'
  element.style.height = `${Math.min(element.scrollHeight, 168)}px`
}

function refreshConnectionMeta(): void {
  void Promise.allSettled([getModels(), getSkills(), getMcpServers()]).then((results) => {
    if (results[0].status === 'fulfilled') models.value = results[0].value || []
    if (results[1].status === 'fulfilled') skills.value = results[1].value || []
    if (results[2].status === 'fulfilled') mcpServers.value = results[2].value || []
  })
}

async function checkConnection(showFeedback = false): Promise<void> {
  if (publicHttpEntry) {
    connection.value = 'offline'
    connectionError.value = PUBLIC_HTTP_ASSISTANT_NOTICE
    displayUrl.value = ''
    if (showFeedback) toastStore.info(PUBLIC_HTTP_ASSISTANT_NOTICE)
    return
  }
  const sequence = ++connectionSequence
  connection.value = 'checking'
  connectionError.value = ''
  const configured = readAssistantLocalEntry()
  displayUrl.value = configured || DEFAULT_LOCAL_ASSISTANT_URL
  try {
    const config = await getEffectiveConfig(undefined, configured || undefined)
    if (sequence !== connectionSequence) return
    effectiveConfig.value = config
    connection.value = 'online'
    refreshConnectionMeta()
    if (showFeedback) toastStore.success('已连接本机排查助手')
    await restoreSavedSession()
  } catch (error) {
    if (sequence !== connectionSequence) return
    if (shouldFallbackToDefaultAssistant(configured, error)) {
      const fallbackBase = assistantFallbackBase()
      const fallbackLabel =
        fallbackBase === DEFAULT_LOCAL_ASSISTANT_URL
          ? `默认地址 ${DEFAULT_LOCAL_ASSISTANT_URL}`
          : `本机同源通道 ${fallbackBase}`
      try {
        const fallbackConfig = await getEffectiveConfig(undefined, fallbackBase)
        if (sequence !== connectionSequence) return
        if (!saveAssistantLocalEntry(DEFAULT_LOCAL_ASSISTANT_URL)) {
          throw new Error('无法在当前浏览器保存默认地址，请检查浏览器存储权限')
        }
        displayUrl.value = DEFAULT_LOCAL_ASSISTANT_URL
        effectiveConfig.value = fallbackConfig
        connection.value = 'online'
        connectionError.value = ''
        toastStore.info(
          `原地址 ${configured} 无法连接，已自动恢复使用${fallbackLabel}`,
        )
        refreshConnectionMeta()
        await restoreSavedSession()
        if (showFeedback) toastStore.success('已连接本机排查助手')
        return
      } catch (fallbackError) {
        if (sequence !== connectionSequence) return
        connectionError.value =
          `${errorMessage(error, '无法连接本机排查助手，请确认本机服务已启动')}；`
          + `${fallbackLabel}也无法连接`
        if (fallbackError instanceof Error && fallbackError.message.includes('保存')) {
          connectionError.value = fallbackError.message
        }
      }
    } else {
      connectionError.value = errorMessage(error, '无法连接本机排查助手，请确认本机服务已启动')
    }
    connection.value = 'offline'
    if (showFeedback) toastStore.error(connectionError.value)
  }
}

async function restoreSavedSession(): Promise<void> {
  if (!sessionId.value || messages.value.length || chatLoading.value) return
  if (restoredSessionId === sessionId.value) return
  const targetId = sessionId.value
  restoredSessionId = targetId
  chatLoading.value = true
  try {
    const raw = await getSessionMessages(targetId)
    if (sessionId.value !== targetId) return
    messages.value = mapHistoryMessages(raw)
    queueScroll()
  } catch (error) {
    if (sessionId.value !== targetId) return
    restoredSessionId = null
    if (error instanceof AssistantHttpError && error.status === 404) {
      sessionId.value = null
      persistSessionState()
      streamNotice.value = '上次会话已不可用，已准备新的空白会话'
    } else {
      streamNotice.value = `上次会话暂时无法恢复：${errorMessage(error, '请稍后重试')}`
    }
  } finally {
    if (sessionId.value === targetId) chatLoading.value = false
  }
}

async function loadIssue(): Promise<void> {
  const sequence = ++issueSequence
  issueError.value = ''
  issuePreview.value = null
  issueDetail.value = null
  summaryDraft.value = ''
  summaryOriginal.value = ''
  contextError.value = ''
  backfillError.value = ''
  duplicateNotice.value = false
  conclusion.value = ''
  sessionRef.value = ''
  confirmed.value = false
  pendingKey = ''
  if (!issueId.value) {
    issueLoading.value = false
    return
  }
  issueLoading.value = true
  try {
    const detail = await workbenchApi.issue(issueId.value)
    if (sequence !== issueSequence) return
    issueDetail.value = detail
    targetStatus.value = normalizeStatus(detail.issue.status)
    rootCause.value = detail.issue.rootCause || ''
    reviewAction.value = detail.issue.reviewAction || ''
    try {
      const preview = await workbenchApi.traceBotPreview(issueId.value)
      if (sequence !== issueSequence) return
      issuePreview.value = preview
      summaryDraft.value = preview.summary
      summaryOriginal.value = preview.summary
    } catch (error) {
      if (sequence !== issueSequence) return
      issueError.value = `问题已加载，但脱敏摘要生成失败：${errorMessage(error, '请重试')}`
    }
  } catch (error) {
    if (sequence !== issueSequence) return
    issueError.value = errorMessage(error, '无法加载问题上下文，请重试')
  } finally {
    if (sequence === issueSequence) issueLoading.value = false
  }
}

function dissociateIssue(): void {
  if (!issueId.value) return
  void router.replace({ name: 'assistant' })
}

function openConnectionSettings(): void {
  if (publicHttpEntry) {
    toastStore.info(PUBLIC_HTTP_ASSISTANT_NOTICE)
    return
  }
  entryDraft.value = readAssistantLocalEntry() || DEFAULT_LOCAL_ASSISTANT_URL
  entryError.value = ''
  connectionDialogOpen.value = true
}

function resetConversationForEndpoint(): void {
  messages.value = []
  sessionId.value = null
  restoredSessionId = null
  agentId.value = generateAgentId()
  persistSessionState()
  composerText.value = ''
  pendingImages.value = []
  retryPayload.value = null
  composerError.value = ''
  streamNotice.value = ''
}

function saveConnectionSettings(): void {
  entryError.value = ''
  const raw = entryDraft.value.trim()
  if (!raw) {
    entryError.value = '请填写本机排查助手地址'
    return
  }
  const parsed = parseTraceBotEntry(raw)
  if (!parsed || parsed.scope !== 'local') {
    entryError.value = '仅支持 localhost、127.0.0.1 或 [::1] 的本机回环地址，不支持公网地址或账号密码'
    return
  }
  const normalized = normalizeAssistantRootEntry(raw)
  if (!normalized) {
    entryError.value = '请填写本机服务根地址，例如 http://127.0.0.1:8090，不要附加 /tracebot 路径'
    return
  }
  const previous = assistantDisplayUrl()
  if (!saveAssistantLocalEntry(normalized)) {
    entryError.value = '无法在当前浏览器保存本机入口，请检查浏览器存储权限'
    return
  }
  displayUrl.value = assistantDisplayUrl()
  connectionDialogOpen.value = false
  if (previous !== displayUrl.value) {
    resetConversationForEndpoint()
    toastStore.info(`连接地址已切换为 ${displayUrl.value}，已开始新会话`)
  } else {
    toastStore.info('连接地址已保存')
  }
  void checkConnection(true).then(() => focusComposer())
}

function fillDefaultConnection(): void {
  entryDraft.value = DEFAULT_LOCAL_ASSISTANT_URL
  entryError.value = ''
}

async function refreshHistory(): Promise<void> {
  const sequence = ++historySequence
  historyLoading.value = true
  historyError.value = ''
  try {
    const list = await listSessions(30)
    if (sequence !== historySequence) return
    sessions.value = list || []
  } catch (error) {
    if (sequence !== historySequence) return
    historyError.value = errorMessage(error, '无法读取本机会话列表')
    sessions.value = []
  } finally {
    if (sequence === historySequence) historyLoading.value = false
  }
}

function openHistory(): void {
  if (isStreaming.value) {
    toastStore.info('正在生成回复，请先停止后再切换会话')
    return
  }
  if (!isOnline.value) {
    if (publicHttpEntry) {
      toastStore.info(PUBLIC_HTTP_ASSISTANT_NOTICE)
      return
    }
    toastStore.error('本机排查助手未连接，无法读取历史会话')
    return
  }
  historyOpen.value = true
  void refreshHistory()
}

function sessionLabel(session: TraceBotSession): string {
  return session.title?.trim() || session.preview?.trim() || '未命名会话'
}

async function selectHistorySession(session: TraceBotSession): Promise<void> {
  if (isStreaming.value) return
  chatLoading.value = true
  historyError.value = ''
  try {
    const raw = await getSessionMessages(session.sessionId)
    messages.value = mapHistoryMessages(raw)
    sessionId.value = session.sessionId
    if (session.agentId) agentId.value = session.agentId
    restoredSessionId = session.sessionId
    persistSessionState()
    historyOpen.value = false
    composerError.value = ''
    streamNotice.value = ''
    retryPayload.value = null
    queueScroll()
    toastStore.success('已恢复本机会话')
  } catch (error) {
    historyError.value = errorMessage(error, '无法恢复该会话')
  } finally {
    chatLoading.value = false
  }
}

function newSession(): void {
  if (isStreaming.value) {
    toastStore.info('正在生成回复，请先停止后再新建会话')
    return
  }
  resetConversationForEndpoint()
  restoredSessionId = null
  toastStore.info('已开始新的本机会话')
  focusComposer()
}

function openContextDialog(): void {
  if (!issueId.value || !issueDetail.value) return
  contextError.value = ''
  if (!summaryDraft.value && issuePreview.value) summaryDraft.value = issuePreview.value.summary
  contextDialogOpen.value = true
}

function restoreAutoSummary(): void {
  summaryDraft.value = summaryOriginal.value
  contextError.value = ''
}

function insertContextDraft(): void {
  const text = summaryDraft.value.trim()
  if (!text) {
    contextError.value = '脱敏摘要为空，请先填写再带入'
    return
  }
  if (text.length > 12000) {
    contextError.value = '摘要超过 12000 字符，请精简后再带入'
    return
  }
  composerText.value = composerText.value.trim()
    ? `${composerText.value.trim()}\n\n${text}`
    : text
  contextDialogOpen.value = false
  composerError.value = ''
  resizeComposer()
  focusComposer()
  toastStore.info('摘要已填入输入框，仍由你检查并主动发送')
}

function ensurePendingKey(): void {
  if (!pendingKey) pendingKey = loadOrCreatePendingKey()
}

function openBackfill(): void {
  if (!issueId.value || !currentIssue.value) return
  ensurePendingKey()
  targetStatus.value = normalizeStatus(currentIssue.value.status)
  rootCause.value = currentIssue.value.rootCause || ''
  reviewAction.value = currentIssue.value.reviewAction || ''
  if (!sessionRef.value && sessionId.value) sessionRef.value = sessionId.value
  confirmed.value = false
  backfillError.value = ''
  duplicateNotice.value = false
  backfillOpen.value = true
}

function useLatestReply(): void {
  const latest = [...messages.value]
    .reverse()
    .find((item) => item.role === 'assistant' && item.content.trim() && !item.streaming && !item.error)
  if (!latest) {
    toastStore.info('当前会话还没有可采用的回复')
    return
  }
  const fullText = latest.content.trim()
  conclusion.value = fullText.slice(0, 8000)
  if (sessionId.value) sessionRef.value = sessionId.value
  confirmed.value = false
  backfillError.value = ''
  toastStore.info(
    fullText.length > 8000
      ? '已采用最近回复，超过 8000 字的部分已截断，请核对后确认'
      : '已采用最近回复，请核对后勾选确认',
  )
}

async function submitBackfill(): Promise<void> {
  if (!canSubmitBackfill.value || !issueId.value) return
  submittingBackfill.value = true
  backfillError.value = ''
  duplicateNotice.value = false
  ensurePendingKey()
  const payload: TraceBotBackfillInput = {
    idempotencyKey: pendingKey,
    summary: summaryDraft.value.trim() || issuePreview.value?.summary || '人工排查回填',
    conclusion: conclusion.value.trim(),
    sessionRef: sessionRef.value.trim(),
    status: targetStatus.value,
    rootCause: rootCause.value.trim(),
    reviewAction: reviewAction.value.trim(),
    confirmed: true,
  }
  try {
    const result = await workbenchApi.backfillTraceBot(issueId.value, payload)
    issueDetail.value = result.issue
    duplicateNotice.value = result.duplicate
    clearPendingKey()
    pendingKey = ''
    confirmed.value = false
    backfillOpen.value = false
    toastStore.success(
      result.duplicate
        ? '该回填已存在，本次未重复写入'
        : '结论已人工确认并回填，问题状态与时间线已更新',
    )
  } catch (error) {
    backfillError.value = errorMessage(error, '回填失败，输入已保留，请核对后重试')
  } finally {
    submittingBackfill.value = false
  }
}

function openFilePicker(): void {
  fileInput.value?.click()
}

function readImageFile(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => resolve(String(reader.result || ''))
    reader.onerror = () => reject(new Error('读取图片失败'))
    reader.readAsDataURL(file)
  })
}

async function handleImageFiles(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement
  const files = Array.from(input.files || [])
  input.value = ''
  if (!files.length) return
  composerError.value = ''
  const next = [...pendingImages.value]
  for (const file of files) {
    if (next.length >= MAX_IMAGES) {
      composerError.value = `单条消息最多添加 ${MAX_IMAGES} 张图片`
      break
    }
    if (!file.type.startsWith('image/')) {
      composerError.value = `「${file.name}」不是图片文件`
      continue
    }
    if (file.size > MAX_IMAGE_BYTES) {
      composerError.value = `「${file.name}」超过 5MB，未添加`
      continue
    }
    try {
      const dataUrl = await readImageFile(file)
      if (!dataUrl.startsWith('data:image/')) continue
      next.push({
        id: newAssistantItemId('img'),
        dataUrl,
        mimeType: file.type,
        name: file.name,
        sizeBytes: file.size,
      })
    } catch {
      composerError.value = `「${file.name}」读取失败`
    }
  }
  pendingImages.value = next
  resizeComposer()
}

function removePendingImage(id: string): void {
  pendingImages.value = pendingImages.value.filter((image) => image.id !== id)
}

function handleComposerInput(): void {
  if (composerError.value && !streamNotice.value) composerError.value = ''
  resizeComposer()
}

function handleComposerKeydown(event: KeyboardEvent): void {
  if (event.key !== 'Enter' || event.shiftKey || event.altKey || event.ctrlKey || event.metaKey) return
  if (event.isComposing) return
  event.preventDefault()
  if (canSend.value) void sendMessage()
}

function removeMessage(id: string): void {
  messages.value = messages.value.filter((item) => item.id !== id)
}

function updateStreamFailure(message: string): void {
  composerError.value = message
}

function applyDonePayload(data: Record<string, unknown>): void {
  const doneSessionId = asString(data.sessionId).trim()
  if (doneSessionId) {
    sessionId.value = doneSessionId
    persistSessionState()
  }
  const mapped = mapDoneMessages(data.messages)
  if (mapped.length) {
    let lastUserIndex = -1
    for (let index = messages.value.length - 1; index >= 0; index -= 1) {
      if (messages.value[index]?.role === 'user') {
        lastUserIndex = index
        break
      }
    }
    const head = lastUserIndex >= 0 ? messages.value.slice(0, lastUserIndex) : []
    const previousUser = lastUserIndex >= 0 ? messages.value[lastUserIndex] : null
    const mappedUser = mapped.find((item) => item.role === 'user')
    if (
      mappedUser
      && (!mappedUser.images || !mappedUser.images.length)
      && previousUser?.images?.length
    ) {
      mappedUser.images = previousUser.images.slice()
    }
    messages.value = [...head, ...mapped]
  }
  for (const item of messages.value) {
    if (item.role === 'assistant') {
      item.streaming = false
      item.status = ''
    }
  }
  if (typeof data.error === 'string' && data.error.trim()) {
    messages.value.push({
      id: newAssistantItemId('done-error'),
      role: 'assistant',
      content: '',
      error: data.error.trim(),
      streaming: false,
      status: '',
      occurredAt: new Date().toISOString(),
    })
    updateStreamFailure(data.error.trim())
  }
  while (messages.value.length) {
    const last = messages.value[messages.value.length - 1]
    if (
      last
      && last.role === 'assistant'
      && !last.content
      && !last.reasoning
      && !last.error
      && !last.status
    ) {
      messages.value.pop()
    } else {
      break
    }
  }
}

function handleStreamEvent(
  event: AssistantStreamEvent,
  state: {
    current: AssistantMessageItem
    sawDone: boolean
    sawError: boolean
    rawContent: string
    tools: Map<string, AssistantMessageItem>
  },
): void {
  const data = event.data
  const type = event.type
  const current = state.current
  if (type === 'meta') {
    const nextAgentId = asString(data.agentId).trim()
    if (nextAgentId) {
      agentId.value = nextAgentId
      persistSessionState()
    }
    current.status = '已连接，等待响应…'
    queueScroll()
    return
  }
  if (type === 'reasoning') {
    current.reasoning = `${current.reasoning || ''}${asString(data.content)}`
    current.status = '思考中…'
    queueScroll()
    return
  }
  if (type === 'chunk') {
    state.rawContent += asString(data.content)
    const parsed = splitThink(state.rawContent)
    current.content = parsed.content
    if (parsed.reasoning) current.reasoning = parsed.reasoning
    current.status = parsed.thinking ? '思考中…' : '生成回复中…'
    queueScroll()
    return
  }
  if (type === 'step_break') {
    const callId = asString(data.callId).trim()
    const existing = callId ? state.tools.get(callId) : null
    if (existing) {
      if (asString(data.toolName)) existing.toolName = asString(data.toolName)
      if (data.args != null) existing.args = data.args
      if (asString(data.status)) existing.toolStatus = asString(data.status)
      return
    }
    if (!current.content && !current.reasoning) removeMessage(current.id)
    const toolName = asString(data.toolName) || 'tool'
    const tool: AssistantMessageItem = {
      id: newAssistantItemId('tool'),
      role: 'tool',
      content: '',
      toolName,
      callId,
      args: data.args ?? '',
      result: null,
      toolStatus: asString(data.status) || 'running',
      durationMs: null,
      occurredAt: new Date().toISOString(),
    }
    messages.value.push(tool)
    if (callId) state.tools.set(callId, tool)
    state.rawContent = ''
    state.current = {
      id: newAssistantItemId('assistant'),
      role: 'assistant',
      content: '',
      reasoning: '',
      streaming: true,
      status: `执行工具 · ${toolName}…`,
      occurredAt: new Date().toISOString(),
    }
    messages.value.push(state.current)
    queueScroll()
    return
  }
  if (type === 'tool_result') {
    const callId = asString(data.callId).trim()
    let found = callId ? state.tools.get(callId) || null : null
    if (!found) {
      for (let index = messages.value.length - 1; index >= 0; index -= 1) {
        const item = messages.value[index]
        if (
          item
          && item.role === 'tool'
          && (!asString(data.toolName) || item.toolName === asString(data.toolName))
        ) {
          found = item
          break
        }
      }
    }
    if (found) {
      if (asString(data.toolName)) found.toolName = asString(data.toolName)
      if (data.args != null) found.args = data.args
      if (data.result != null) found.result = data.result
      if (asString(data.status)) found.toolStatus = asString(data.status)
      if (typeof data.durationMs === 'number') found.durationMs = data.durationMs
      if (callId && !found.callId) found.callId = callId
    }
    const failed = String(found?.toolStatus || '').toLowerCase() === 'error'
    state.current.status = `${failed ? '工具失败 · ' : '工具完成 · '}${asString(data.toolName) || 'tool'}`
    queueScroll()
    return
  }
  if (type === 'finish') {
    state.current.streaming = false
    state.current.status = ''
    return
  }
  if (type === 'done') {
    state.sawDone = true
    applyDonePayload(data)
    return
  }
  if (type === 'error') {
    state.sawError = true
    const message = asString(data.message) || asString(data.error) || '本机排查助手返回未知错误'
    state.current.streaming = false
    state.current.status = ''
    state.current.error = `流式错误：${message}`
    updateStreamFailure(`排查失败：${message}`)
  }
}

async function sendMessage(retry?: RetryPayload): Promise<void> {
  if (!isOnline.value) {
    connectionError.value = publicHttpEntry
      ? PUBLIC_HTTP_ASSISTANT_NOTICE
      : '无法连接本机排查助手，请确认本机服务已启动并重试'
    return
  }
  if (isStreaming.value) return
  const message = (retry?.message ?? composerText.value).trim()
  const imageSource: AssistantImage[] = retry
    ? retry.images
    : pendingImages.value.map(({ id: _id, ...image }) => image)
  if (!message) {
    composerError.value = '请输入要排查的问题或现象描述'
    return
  }
  composerError.value = ''
  streamNotice.value = ''
  retryPayload.value = null
  const attempt: RetryPayload = {
    message,
    images: imageSource.map((image) => ({ ...image })),
  }
  composerText.value = ''
  pendingImages.value = []
  resizeComposer()
  cancelRequested = false
  const sequence = ++sendSequence
  const userItem: AssistantMessageItem = {
    id: newAssistantItemId('user'),
    role: 'user',
    content: message,
    images: attempt.images,
    occurredAt: new Date().toISOString(),
  }
  const assistantItem: AssistantMessageItem = {
    id: newAssistantItemId('assistant'),
    role: 'assistant',
    content: '',
    reasoning: '',
    streaming: true,
    status: '连接本机排查助手…',
    occurredAt: new Date().toISOString(),
  }
  messages.value.push(userItem, assistantItem)
  queueScroll()
  isStreaming.value = true
  activeController = new AbortController()
  const streamState = {
    current: assistantItem,
    sawDone: false,
    sawError: false,
    rawContent: '',
    tools: new Map<string, AssistantMessageItem>(),
  }
  try {
    const request: Parameters<typeof streamAssistantMessage>[0] = {
      agentId: agentId.value,
      message,
      approvalMode: 'FULL_OPEN',
    }
    const cwd = effectiveConfig.value?.agent?.['default-cwd']
    if (cwd && cwd.trim()) request.cwd = cwd
    if (attempt.images.length) request.images = attempt.images.map((image) => image.dataUrl)
    await streamAssistantMessage(
      request,
      (event) => {
        if (sequence !== sendSequence) return
        handleStreamEvent(event, streamState)
      },
      activeController.signal,
    )
    if (sequence !== sendSequence) return
    if (!streamState.sawDone && !streamState.sawError && !cancelRequested) {
      const partial = Boolean(streamState.current.content || streamState.current.reasoning)
      if (partial) {
        streamState.current.streaming = false
        streamState.current.status = ''
        streamState.current.error = '流式响应提前结束，没有收到完成确认'
        updateStreamFailure('回复中断，已保留已生成内容，可重试上次提问')
        retryPayload.value = attempt
      } else {
        messages.value = messages.value.filter(
          (item) => item.id !== userItem.id && item.id !== assistantItem.id,
        )
        composerText.value = attempt.message
        pendingImages.value = attempt.images.map((image) => ({
          ...image,
          id: newAssistantItemId('img'),
        }))
        updateStreamFailure('流式响应提前结束，没有收到完成确认，内容已恢复到输入框')
      }
    } else if (cancelRequested) {
      streamState.current.streaming = false
      streamState.current.status = ''
      streamNotice.value = '本次回复已停止，可继续补充问题或重试上次提问'
      if (streamState.current.content || streamState.current.reasoning) retryPayload.value = attempt
    }
  } catch (error) {
    if (sequence !== sendSequence) return
    if (cancelRequested || (error instanceof DOMException && error.name === 'AbortError')) {
      streamState.current.streaming = false
      streamState.current.status = ''
      streamNotice.value = '本次回复已停止，可继续补充问题或重试上次提问'
      if (streamState.current.content || streamState.current.reasoning) retryPayload.value = attempt
    } else {
      const text = errorMessage(error, '发送到本机排查助手失败')
      if (!streamState.current.content && !streamState.current.reasoning) {
        messages.value = messages.value.filter(
          (item) => item.id !== userItem.id && item.id !== assistantItem.id,
        )
        composerText.value = attempt.message
        pendingImages.value = attempt.images.map((image) => ({
          ...image,
          id: newAssistantItemId('img'),
        }))
        retryPayload.value = null
        updateStreamFailure(`${text}，内容已恢复到输入框`)
      } else {
        streamState.current.streaming = false
        streamState.current.status = ''
        streamState.current.error = text
        retryPayload.value = attempt
        updateStreamFailure(`${text}，已保留已生成内容`)
      }
      if (text.includes('无法连接') || text.includes('超时')) {
        connection.value = 'offline'
        connectionError.value = text
      }
    }
  } finally {
    if (sequence === sendSequence) {
      isStreaming.value = false
      activeController = null
      cancelRequested = false
      for (const item of messages.value) {
        if (item.streaming) {
          item.streaming = false
          if (item.status?.startsWith('连接') || item.status?.startsWith('执行')) item.status = ''
        }
      }
      queueScroll()
      focusComposer()
    }
  }
}

async function stopStreaming(): Promise<void> {
  if (!isStreaming.value) return
  cancelRequested = true
  const targetAgent = agentId.value
  activeController?.abort()
  try {
    await cancelAgent(targetAgent)
  } catch {
    // 即使取消失败也先中断当前浏览器的读取，避免界面继续卡在生成中。
  }
}

function retryLast(): void {
  if (!retryPayload.value || isStreaming.value) return
  void sendMessage(retryPayload.value)
}

function dismissComposerError(): void {
  composerError.value = ''
  if (!isStreaming.value) retryPayload.value = null
}

function copyWithFallback(text: string): boolean {
  const area = document.createElement('textarea')
  area.value = text
  area.setAttribute('readonly', '')
  area.style.position = 'fixed'
  area.style.opacity = '0'
  document.body.appendChild(area)
  area.select()
  const ok = document.execCommand('copy')
  document.body.removeChild(area)
  return ok
}

async function copyText(text: string, successMessage: string): Promise<void> {
  const value = text.trim()
  if (!value) return
  try {
    if (navigator.clipboard?.writeText) {
      try {
        await navigator.clipboard.writeText(value)
      } catch {
        if (!copyWithFallback(value)) throw new Error('copy failed')
      }
    } else if (!copyWithFallback(value)) {
      throw new Error('copy failed')
    }
    toastStore.success(successMessage)
  } catch {
    toastStore.error('复制失败，请手动选择文本复制')
  }
}

function copyAssistantReply(item: AssistantMessageItem): void {
  void copyText(item.content, '已复制回复内容')
}

function copyLocalAssistantEntry(): void {
  void copyText(LOCAL_ASSISTANT_ENTRY_URL, '已复制本机入口地址')
}

function onResize(): void {
  resizeComposer()
}

function onBrowserOnline(): void {
  if (connection.value === 'offline') void checkConnection()
}

watch(issueId, () => {
  void loadIssue()
})

watch(pendingImages, () => queueScroll(), { deep: true })

onMounted(() => {
  window.addEventListener('resize', onResize)
  window.addEventListener('online', onBrowserOnline)
  void checkConnection()
  if (issueId.value) void loadIssue()
  void nextTick(resizeComposer)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', onResize)
  window.removeEventListener('online', onBrowserOnline)
  if (scrollFrame) cancelAnimationFrame(scrollFrame)
  if (isStreaming.value) {
    cancelRequested = true
    activeController?.abort()
    void cancelAgent(agentId.value).catch(() => undefined)
  }
})
</script>

<template>
  <div class="asst-page">
    <header class="asst-header">
      <div class="asst-title-block">
        <span class="asst-mark" aria-hidden="true">
          <Sparkles :size="15" />
        </span>
        <div class="asst-title-copy">
          <div class="asst-title-line">
            <h1>排查助手</h1>
            <span class="asst-local-tag">本机 TraceBot</span>
          </div>
          <p>直接描述现象开始排查；对话只在本机服务与本页之间传输</p>
        </div>
      </div>
      <div class="asst-header-actions">
        <button
          type="button"
          class="asst-status-chip"
          :class="`is-${connection}`"
          :title="connectionError || `当前地址：${displayUrl}`"
          :disabled="isChecking"
          @click="checkConnection(true)"
        >
          <Loader2 v-if="isChecking" :size="13" class="asst-spin" />
          <span v-else class="asst-status-dot" />
          {{ connectionLabel }}
          <RefreshCw v-if="!isChecking" :size="12" class="asst-status-refresh" />
        </button>
        <button type="button" class="asst-button" :disabled="isStreaming" @click="newSession">
          <MessageSquarePlus :size="14" />
          <span>新会话</span>
        </button>
        <button type="button" class="asst-button" :disabled="isChecking" @click="openHistory">
          <History :size="14" />
          <span>历史会话</span>
        </button>
        <button type="button" class="asst-button" @click="openConnectionSettings">
          <Settings2 :size="14" />
          <span>连接设置</span>
        </button>
      </div>
    </header>

    <section v-if="issueId" class="asst-issue-bar" aria-label="关联问题">
      <div class="asst-issue-main">
        <span class="asst-issue-kicker">当前问题</span>
        <template v-if="issueLoading">
          <span class="asst-issue-title is-loading">正在载入问题上下文…</span>
        </template>
        <template v-else-if="currentIssue">
          <span class="asst-issue-title">{{ currentIssue.title }}</span>
          <span class="asst-issue-status" :class="`status-${currentIssue.status}`">
            {{ currentStatusLabel }}
          </span>
          <span v-if="currentIssue.reviewAction || currentIssue.rootCause" class="asst-issue-next">
            下一步：{{ currentIssue.reviewAction || currentIssue.rootCause }}
          </span>
        </template>
        <span v-else class="asst-issue-title is-error">
          {{ issueError || '问题上下文不可用' }}
        </span>
      </div>
      <div class="asst-issue-actions">
        <button
          v-if="currentIssue && !issueLoading"
          type="button"
          class="asst-button asst-button-accent"
          @click="openContextDialog"
        >
          <ShieldCheck :size="14" />带入问题上下文
        </button>
        <button
          v-if="currentIssue && !issueLoading"
          type="button"
          class="asst-button"
          @click="openBackfill"
        >
          <CheckCircle2 :size="14" />人工确认回填
        </button>
        <button
          v-if="issueError && issueId"
          type="button"
          class="asst-button"
          @click="loadIssue"
        >
          <RefreshCw :size="14" />重试加载
        </button>
        <button
          v-if="currentIssue"
          type="button"
          class="asst-button asst-button-quiet"
          @click="router.push(`/issues/${currentIssue.id}`)"
        >
          查看问题<ArrowRight :size="13" />
        </button>
        <button
          type="button"
          class="asst-icon-button"
          aria-label="取消关联问题"
          title="取消关联问题"
          @click="dissociateIssue"
        >
          <X :size="14" />
        </button>
      </div>
    </section>

    <div v-if="publicHttpEntry" class="asst-offline is-public" role="status">
      <div class="asst-offline-main">
        <span class="asst-offline-icon"><TriangleAlert :size="17" /></span>
        <div>
          <strong>请在本机打开排查助手</strong>
          <p>{{ PUBLIC_HTTP_ASSISTANT_NOTICE }}</p>
        </div>
      </div>
      <div class="asst-offline-actions">
        <a class="asst-button asst-button-accent" :href="LOCAL_ASSISTANT_ENTRY_URL">
          <ArrowRight :size="14" />打开本机入口
        </a>
        <button type="button" class="asst-button" @click="copyLocalAssistantEntry">
          <Clipboard :size="14" />复制地址
        </button>
      </div>
    </div>
    <div v-else-if="connection === 'offline'" class="asst-offline" role="alert">
      <div class="asst-offline-main">
        <span class="asst-offline-icon"><TriangleAlert :size="17" /></span>
        <div>
          <strong>无法连接本机排查助手</strong>
          <p>{{ connectionError || '请确认本机服务已启动，再点击重试。' }}</p>
          <code>{{ displayUrl }}</code>
        </div>
      </div>
      <div class="asst-offline-actions">
        <button type="button" class="asst-button asst-button-accent" :disabled="isChecking" @click="checkConnection(true)">
          <RefreshCw :size="14" />重试连接
        </button>
        <button type="button" class="asst-button" @click="openConnectionSettings">
          <Settings2 :size="14" />连接设置
        </button>
      </div>
    </div>

    <div class="asst-body">
      <section class="asst-chat" aria-label="排查对话">
        <div ref="messageScroll" class="asst-messages">
          <div v-if="chatLoading" class="asst-loading">
            <Loader2 :size="16" class="asst-spin" />正在恢复上次本机会话…
          </div>

          <div v-else-if="!hasMessages" class="asst-empty">
            <span class="asst-empty-mark" aria-hidden="true">
              <Sparkles :size="20" />
            </span>
            <h2>从当前现象开始</h2>
            <p>
              不用先建问题，也不用选择上下文。把报错、异常现象或想核对的内容直接发给我；
              需要关联问题时，再用上方入口带入已脱敏摘要。
            </p>
            <div class="asst-starters">
              <button type="button" @click="composerText = '这个接口偶发 500，先帮我梳理排查步骤：'">
                梳理接口报错
              </button>
              <button type="button" @click="composerText = '我有一条异常日志，帮我判断需要哪些证据：'">
                判断日志证据
              </button>
              <button type="button" @click="composerText = '这个问题可能和最近改动有关，先帮我列核对清单：'">
                列核对清单
              </button>
            </div>
            <p class="asst-empty-note">
              点击只会填到输入框，不会自动发送。本页不会把对话或图片上传到工作台云端。
            </p>
          </div>

          <template v-else>
            <div
              v-for="item in messages"
              :key="item.id"
              class="asst-message"
              :class="[`role-${item.role}`, { 'is-error': item.error }]"
            >
              <template v-if="item.role === 'user'">
                <div class="asst-user-block">
                  <div v-if="item.images?.length" class="asst-message-images">
                    <img
                      v-for="(image, imageIndex) in item.images"
                      :key="`${item.id}-image-${imageIndex}`"
                      :src="image.dataUrl"
                      :alt="image.name || '用户上传的图片'"
                    />
                  </div>
                  <div class="asst-user-bubble">{{ item.content }}</div>
                  <span v-if="item.occurredAt" class="asst-message-time">{{ formatTime(item.occurredAt) }}</span>
                </div>
              </template>

              <template v-else-if="item.role === 'tool'">
                <details class="asst-tool-card">
                  <summary>
                    <span class="asst-tool-icon"><Wrench :size="13" /></span>
                    <span class="asst-tool-name">{{ item.toolName || 'tool' }}</span>
                    <span
                      class="asst-tool-status"
                      :class="{ failed: item.toolStatus === 'error' }"
                    >
                      {{ toolStatusLabel(item.toolStatus) }}
                    </span>
                    <span v-if="item.durationMs != null" class="asst-tool-duration">
                      {{ formatDuration(item.durationMs) }}
                    </span>
                  </summary>
                  <div class="asst-tool-body">
                    <div v-if="item.args">
                      <span>参数</span>
                      <pre>{{ truncateDisplay(formatToolValue(item.args), 3000) }}</pre>
                    </div>
                    <div v-if="item.result != null">
                      <span>结果</span>
                      <pre>{{ truncateDisplay(formatToolValue(item.result), 6000) }}</pre>
                    </div>
                  </div>
                </details>
              </template>

              <template v-else>
                <span class="asst-avatar" aria-hidden="true">T</span>
                <div class="asst-assistant-block">
                  <div class="asst-message-head">
                    <strong>TraceBot</strong>
                    <span v-if="item.streaming" class="asst-streaming-status">
                      <Loader2 :size="12" class="asst-spin" />{{ item.status || '生成回复中…' }}
                    </span>
                    <span v-else-if="item.occurredAt" class="asst-message-time">{{ formatTime(item.occurredAt) }}</span>
                  </div>
                  <details v-if="item.reasoning" class="asst-think">
                    <summary>思考过程</summary>
                    <div class="md-body" v-html="renderAssistantMarkdown(item.reasoning)" />
                  </details>
                  <div v-if="item.content" class="md-body asst-reply" v-html="renderAssistantMarkdown(item.content)" />
                  <p v-else-if="item.streaming" class="asst-waiting">正在等待本机排查助手返回内容…</p>
                  <div v-if="item.error" class="asst-message-error" role="alert">
                    <TriangleAlert :size="14" />
                    <span>{{ item.error }}</span>
                  </div>
                  <div v-if="item.content && !item.streaming" class="asst-message-actions">
                    <button type="button" @click="copyAssistantReply(item)">
                      <Clipboard :size="13" />复制回复
                    </button>
                    <button
                      v-if="issueId && !item.error"
                      type="button"
                      @click="openBackfill"
                    >
                      <CheckCircle2 :size="13" />人工回填
                    </button>
                  </div>
                </div>
              </template>
            </div>
          </template>
        </div>

        <div class="asst-composer-wrap">
          <div v-if="composerError" class="asst-composer-alert" role="alert">
            <span>{{ composerError }}</span>
            <div v-if="retryPayload && !isStreaming">
              <button type="button" class="asst-inline-link" @click="retryLast">重试上次提问</button>
              <button type="button" class="asst-inline-link" @click="dismissComposerError">关闭</button>
            </div>
            <button v-else type="button" class="asst-inline-link" @click="dismissComposerError">关闭</button>
          </div>
          <div v-if="streamNotice" class="asst-stream-notice" role="status">
            <span>{{ streamNotice }}</span>
            <button
              v-if="retryPayload && !isStreaming"
              type="button"
              class="asst-inline-link"
              @click="retryLast"
            >
              重试上次提问
            </button>
          </div>

          <div class="asst-composer" :class="{ disabled: !isOnline }">
            <div v-if="pendingImages.length" class="asst-pending-images">
              <div v-for="image in pendingImages" :key="image.id" class="asst-pending-image">
                <img :src="image.dataUrl" :alt="image.name || '待发送图片'" />
                <button
                  type="button"
                  aria-label="移除图片"
                  title="移除图片"
                  @click="removePendingImage(image.id)"
                >
                  <X :size="11" />
                </button>
              </div>
            </div>
            <textarea
              ref="composerInput"
              v-model="composerText"
              class="asst-composer-input"
              rows="2"
              maxlength="8000"
              :disabled="!isOnline"
              :placeholder="publicHttpEntry ? '请在本机打开 https://127.0.0.1:18443/assistant 使用排查助手' : isOnline ? '描述问题、粘贴报错，或从上方带入已确认的脱敏摘要…' : '本机排查助手未连接，连接后即可输入'"
              aria-label="给排查助手发消息"
              @input="handleComposerInput"
              @keydown="handleComposerKeydown"
            />
            <div class="asst-composer-foot">
              <div class="asst-composer-tools">
                <input
                  ref="fileInput"
                  type="file"
                  accept="image/*"
                  multiple
                  class="asst-file-input"
                  aria-label="添加图片"
                  @change="handleImageFiles"
                />
                <button
                  type="button"
                  class="asst-tool-button"
                  :disabled="!isOnline || isStreaming"
                  title="添加图片，最多 4 张，单张不超过 5MB"
                  @click="openFilePicker"
                >
                  <ImagePlus :size="15" />图片
                </button>
                <span class="asst-composer-hint">Enter 发送 · Shift+Enter 换行</span>
              </div>
              <div class="asst-composer-actions">
                <span class="asst-local-note">仅本机回环</span>
                <button
                  v-if="isStreaming"
                  type="button"
                  class="asst-button asst-stop-button"
                  @click="stopStreaming"
                >
                  <Square :size="12" />停止生成
                </button>
                <button
                  v-else
                  type="button"
                  class="asst-send-button"
                  :disabled="!canSend"
                  @click="sendMessage()"
                >
                  <Send :size="14" />发送
                </button>
              </div>
            </div>
          </div>
          <p class="asst-composer-disclaimer">
            <ShieldCheck :size="12" />
            对话与图片只发往本机排查助手；工作台不会自动发送、不会自动回填，也不会把内容同步到云端。
          </p>
        </div>
      </section>

      <aside class="asst-rail" aria-label="排查上下文">
        <section class="asst-rail-card">
          <div class="asst-rail-head">
            <span>当前范围</span>
            <Sparkles :size="14" />
          </div>
          <template v-if="currentIssue">
            <strong class="asst-rail-title">{{ currentIssue.title }}</strong>
            <div class="asst-rail-tags">
              <span class="asst-mini-tag" :class="`status-${currentIssue.status}`">{{ currentStatusLabel }}</span>
              <span v-if="currentIssue.systemName" class="asst-mini-tag">{{ currentIssue.systemName }}</span>
            </div>
            <p class="asst-rail-note">
              {{ currentIssue.reviewAction || currentIssue.rootCause || '尚未填写下一步。' }}
            </p>
            <div class="asst-rail-actions">
              <button type="button" @click="openContextDialog">带入脱敏摘要</button>
              <button type="button" @click="router.push(`/issues/${currentIssue.id}`)">问题详情</button>
            </div>
            <p v-if="issuePreview?.redacted" class="asst-redaction-note">
              自动处理：{{ redactionLabel || '敏感字段' }}
            </p>
          </template>
          <template v-else>
            <strong class="asst-rail-title">独立排查</strong>
            <p class="asst-rail-note">
              当前对话不绑定问题，可直接开始。需要留痕时，从问题页进入并确认回填即可。
            </p>
          </template>
        </section>

        <section class="asst-rail-card">
          <div class="asst-rail-head">
            <span>本机助手</span>
            <span class="asst-rail-state" :class="`is-${connection}`">{{ connectionLabel }}</span>
          </div>
          <dl class="asst-meta-list">
            <div>
              <dt>模型</dt>
              <dd :title="modelDetail">{{ modelLabel }}</dd>
            </div>
            <div>
              <dt>Skill</dt>
              <dd>{{ isOnline ? (skillsEnabled ? `${enabledSkillsCount} 个可用` : '未启用') : '—' }}</dd>
            </div>
            <div>
              <dt>MCP</dt>
              <dd>{{ isOnline ? (mcpEnabled ? (mcpCount ? `${mcpCount} 个已配置` : '未配置') : '未启用') : '—' }}</dd>
            </div>
            <div>
              <dt>工具</dt>
              <dd>{{ isOnline ? toolsLabel : '—' }}</dd>
            </div>
          </dl>
          <p class="asst-rail-foot">入口仅保存在当前浏览器，模型、Skill 与 MCP 权限沿用本机 TraceBot 配置。</p>
        </section>

        <section class="asst-rail-card asst-boundary-card">
          <div class="asst-rail-head">
            <span>数据边界</span>
            <ShieldCheck :size="14" />
          </div>
          <ul>
            <li>对话经本机同源 /__tracebot 转发到回环服务，不经工作台云端。</li>
            <li>问题摘要仅在确认后填入输入框，不会自动发送。</li>
            <li>结论必须人工勾选确认后，才会回填状态与时间线。</li>
          </ul>
        </section>
      </aside>
    </div>

    <Dialog
      :open="connectionDialogOpen"
      title="连接本机排查助手"
      :width="540"
      @close="connectionDialogOpen = false"
    >
      <div class="asst-dialog-copy">
        <p>
          本机回环页面默认经同源 <code>/__tracebot</code> 访问本机服务，不再由浏览器直连
          <code>127.0.0.1:8090</code>。下方用于显示或兼容其他显式保存的本机回环根地址；
          旧 19390 等失效预览配置会自动清理，入口只保存在当前浏览器，不写入账号、云端或 URL。
        </p>
        <label class="asst-field">
          本机服务地址
          <input
            v-model="entryDraft"
            type="url"
            placeholder="http://127.0.0.1:8090"
            aria-label="本机排查助手地址"
            @keydown.enter.prevent="saveConnectionSettings"
          />
        </label>
        <p v-if="entryError" class="asst-form-error" role="alert">{{ entryError }}</p>
        <p class="asst-field-help">
          填入默认地址会恢复本机服务概念地址 http://127.0.0.1:8090；实际请求在本机页面走同源代理。
          不接受公网地址、账号密码、旧预览端口或 /tracebot 子路径。
        </p>
      </div>
      <template #footer>
        <button type="button" class="asst-button asst-button-quiet" @click="fillDefaultConnection">
          填入默认地址
        </button>
        <button type="button" class="asst-button" @click="connectionDialogOpen = false">取消</button>
        <button type="button" class="asst-button asst-button-accent" @click="saveConnectionSettings">
          保存并连接
        </button>
      </template>
    </Dialog>

    <Dialog
      :open="contextDialogOpen"
      title="确认带入问题上下文"
      :width="640"
      @close="contextDialogOpen = false"
    >
      <div class="asst-dialog-copy">
        <div class="asst-context-summary">
          <strong>{{ currentIssue?.title || '问题上下文' }}</strong>
          <span v-if="redactionLabel" class="asst-redact-badge">{{ redactionLabel }} 已自动脱敏</span>
          <span v-else class="asst-redact-badge is-plain">未检测到常见敏感格式</span>
        </div>
        <p>
          下方摘要只包含问题字段，不含笔记正文、路径、日志和密钥。请人工检查并删改；
          确认后只会填入输入框，仍需由你主动点击发送。
        </p>
        <textarea
          v-model="summaryDraft"
          class="asst-textarea"
          rows="11"
          maxlength="12000"
          aria-label="脱敏问题摘要"
          placeholder="检查并删改要带入排查助手的必要摘要"
        />
        <div class="asst-textarea-foot">
          <span>{{ summaryDraft.trim().length }} / 12000 字符</span>
          <button
            v-if="summaryOriginal"
            type="button"
            class="asst-inline-link"
            @click="restoreAutoSummary"
          >
            恢复自动摘要
          </button>
        </div>
        <p v-if="contextError" class="asst-form-error" role="alert">{{ contextError }}</p>
      </div>
      <template #footer>
        <button type="button" class="asst-button" @click="contextDialogOpen = false">取消</button>
        <button
          type="button"
          class="asst-button asst-button-accent"
          :disabled="!summaryDraft.trim()"
          @click="insertContextDraft"
        >
          <Check :size="14" />确认并填入输入框
        </button>
      </template>
    </Dialog>

    <Dialog
      :open="backfillOpen"
      title="人工确认回填"
      :width="640"
      @close="backfillOpen = false"
    >
      <div class="asst-dialog-copy">
        <p>
          仅在勾选确认后更新问题状态、根因/下一步并追加时间线；相同操作重复提交会按幂等键去重。
        </p>
        <div class="asst-backfill-target">
          <span>回填到</span>
          <strong>{{ currentIssue?.title }}</strong>
        </div>
        <div class="asst-form-grid">
          <label class="asst-field asst-span-2">
            结论 / 排查摘要 *
            <textarea
              v-model="conclusion"
              class="asst-textarea is-compact"
              rows="5"
              maxlength="8000"
              aria-label="回填结论"
              placeholder="核对并填写你确认的结论"
            />
          </label>
          <div v-if="hasLatestReply" class="asst-span-2 asst-use-latest">
            <button type="button" class="asst-inline-link" @click="useLatestReply">
              采用当前会话最近一条回复
            </button>
            <span>只会填入上方结论栏，不会提交。</span>
          </div>
          <label class="asst-field">
            回填后状态
            <select v-model="targetStatus" aria-label="回填后的状态">
              <option v-for="option in statusOptions" :key="option.value" :value="option.value">
                {{ option.label }}
              </option>
            </select>
          </label>
          <label class="asst-field">
            会话引用（可选）
            <input
              v-model="sessionRef"
              maxlength="512"
              aria-label="排查助手会话引用"
              placeholder="当前排查助手会话 ID"
            />
          </label>
          <label class="asst-field asst-span-2">
            更新根因（可选）
            <textarea
              v-model="rootCause"
              class="asst-textarea is-compact"
              rows="3"
              maxlength="8000"
              aria-label="更新根因"
              placeholder="留空则保留原根因"
            />
          </label>
          <label class="asst-field asst-span-2">
            更新下一步（可选）
            <input
              v-model="reviewAction"
              maxlength="512"
              aria-label="更新下一步"
              placeholder="留空则保留原下一步"
            />
          </label>
        </div>
        <label class="asst-confirm-line">
          <input v-model="confirmed" type="checkbox" />
          <span>我已人工核对结论和会话引用，确认将其回填到该问题。</span>
        </label>
        <p v-if="backfillError" class="asst-form-error" role="alert">
          {{ backfillError }} 输入已保留，可直接重试。
        </p>
      </div>
      <template #footer>
        <button type="button" class="asst-button" :disabled="submittingBackfill" @click="backfillOpen = false">
          取消，不写入
        </button>
        <button
          type="button"
          class="asst-button asst-button-accent"
          :disabled="!canSubmitBackfill"
          @click="submitBackfill"
        >
          <Loader2 v-if="submittingBackfill" :size="14" class="asst-spin" />
          <CheckCircle2 v-else :size="14" />
          {{ submittingBackfill ? '回填中…' : backfillError ? '重试提交' : '确认回填' }}
        </button>
      </template>
    </Dialog>

    <Dialog
      :open="historyOpen"
      title="本机历史会话"
      :width="660"
      @close="historyOpen = false"
    >
      <div class="asst-dialog-copy">
        <p>会话列表来自本机排查助手，只显示在当前页面，不写入工作台云端。</p>
        <div v-if="historyLoading" class="asst-history-state">
          <Loader2 :size="15" class="asst-spin" />正在读取本机会话…
        </div>
        <div v-else-if="historyError" class="asst-form-error" role="alert">
          {{ historyError }}
          <button type="button" class="asst-inline-link" @click="refreshHistory">重试</button>
        </div>
        <div v-else-if="!sessions.length" class="asst-history-state">还没有本机会话记录。</div>
        <div v-else class="asst-history-list">
          <button
            v-for="session in sessions"
            :key="session.sessionId"
            type="button"
            class="asst-history-item"
            :class="{ active: session.sessionId === sessionId }"
            @click="selectHistorySession(session)"
          >
            <span class="asst-history-title">{{ sessionLabel(session) }}</span>
            <span class="asst-history-meta">
              {{ formatTime(session.createdAt) }}
              <template v-if="session.status"> · {{ session.status }}</template>
            </span>
          </button>
        </div>
      </div>
      <template #footer>
        <button type="button" class="asst-button" :disabled="historyLoading" @click="refreshHistory">
          <RefreshCw :size="14" />刷新列表
        </button>
        <button type="button" class="asst-button asst-button-accent" @click="historyOpen = false">关闭</button>
      </template>
    </Dialog>
  </div>
</template>

<style scoped>
.asst-page {
  display: flex;
  height: 100%;
  min-height: 0;
  flex-direction: column;
  overflow: hidden;
  background: var(--bg-app);
  color: var(--text);
}

.asst-header {
  display: flex;
  flex: none;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  padding: 13px clamp(14px, 2.5vw, 32px);
  border-bottom: 1px solid var(--border);
  background: var(--bg-surface);
}

.asst-title-block {
  display: flex;
  min-width: 0;
  align-items: center;
  gap: 10px;
}

.asst-mark {
  display: grid;
  width: 32px;
  height: 32px;
  flex: none;
  place-items: center;
  border: 1px solid var(--accent-soft);
  border-radius: 10px;
  background: var(--accent-soft);
  color: var(--accent);
}

.asst-title-copy {
  min-width: 0;
}

.asst-title-line {
  display: flex;
  align-items: center;
  gap: 8px;
}

.asst-title-line h1 {
  color: var(--text-strong);
  font-family: 'Iowan Old Style', 'Songti SC', 'STSong', 'Noto Serif CJK SC', serif;
  font-size: 20px;
  font-weight: 650;
  letter-spacing: 0.01em;
  line-height: 1.2;
}

.asst-local-tag {
  padding: 2px 7px;
  border: 1px solid var(--border);
  border-radius: 999px;
  color: var(--text-muted);
  font-size: 10.5px;
  font-weight: 600;
  white-space: nowrap;
}

.asst-title-copy p {
  margin-top: 3px;
  overflow: hidden;
  color: var(--text-muted);
  font-size: 11.5px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.asst-header-actions {
  display: flex;
  flex: none;
  align-items: center;
  gap: 7px;
  flex-wrap: wrap;
  justify-content: flex-end;
}

.asst-status-chip,
.asst-button,
.asst-icon-button,
.asst-send-button,
.asst-tool-button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  border: 1px solid var(--border);
  background: var(--bg-surface);
  color: var(--text);
  font-size: 12px;
  font-weight: 600;
  line-height: 1;
  white-space: nowrap;
  transition: border-color 120ms ease, background-color 120ms ease, color 120ms ease;
}

.asst-button {
  min-height: 32px;
  padding: 0 10px;
  border-radius: 8px;
  text-decoration: none;
}

.asst-button:hover:not(:disabled),
.asst-status-chip:hover:not(:disabled),
.asst-tool-button:hover:not(:disabled) {
  border-color: var(--border-strong);
  background: var(--bg-subtle);
  color: var(--text-strong);
}

.asst-button:disabled,
.asst-send-button:disabled,
.asst-tool-button:disabled,
.asst-status-chip:disabled {
  cursor: not-allowed;
  opacity: 0.5;
}

.asst-button-accent {
  border-color: var(--accent);
  background: var(--accent);
  color: var(--accent-contrast);
}

.asst-button-accent:hover:not(:disabled) {
  border-color: var(--accent-hover);
  background: var(--accent-hover);
  color: var(--accent-contrast);
}

.asst-button-quiet {
  border-color: transparent;
  background: transparent;
  color: var(--text-muted);
}

.asst-status-chip {
  min-height: 30px;
  padding: 0 9px;
  border-radius: 999px;
  color: var(--text-muted);
  font-size: 11px;
}

.asst-status-chip.is-online {
  border-color: var(--accent-soft);
  background: var(--accent-soft);
  color: var(--accent);
}

.asst-status-chip.is-offline {
  border-color: var(--tag-red-soft);
  background: var(--tag-red-soft);
  color: var(--tag-red-text);
}

.asst-status-dot {
  width: 6px;
  height: 6px;
  border-radius: 999px;
  background: currentColor;
}

.asst-status-refresh {
  opacity: 0.65;
}

.asst-spin {
  animation: asst-spin 900ms linear infinite;
}

@keyframes asst-spin {
  to {
    transform: rotate(360deg);
  }
}

.asst-issue-bar {
  display: flex;
  flex: none;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 9px clamp(14px, 2.5vw, 32px);
  border-bottom: 1px solid var(--border);
  background: var(--bg-subtle);
}

.asst-issue-main {
  display: flex;
  min-width: 0;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.asst-issue-kicker {
  color: var(--text-faint);
  font-size: 10.5px;
  font-weight: 650;
  letter-spacing: 0.06em;
}

.asst-issue-title {
  max-width: min(42vw, 540px);
  overflow: hidden;
  color: var(--text-strong);
  font-size: 12.5px;
  font-weight: 650;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.asst-issue-title.is-loading {
  color: var(--text-muted);
  font-weight: 500;
}

.asst-issue-title.is-error {
  color: var(--danger);
  font-weight: 550;
}

.asst-issue-status,
.asst-mini-tag {
  padding: 2px 7px;
  border-radius: 999px;
  background: var(--tag-amber-soft);
  color: var(--tag-amber-text);
  font-size: 10.5px;
  font-weight: 600;
  white-space: nowrap;
}

.asst-issue-status.status-review,
.asst-mini-tag.status-review {
  background: var(--tag-orange-soft);
  color: var(--tag-orange-text);
}

.asst-issue-status.status-resolved,
.asst-mini-tag.status-resolved {
  background: var(--tag-green-soft);
  color: var(--tag-green-text);
}

.asst-issue-next {
  max-width: min(36vw, 440px);
  overflow: hidden;
  color: var(--text-muted);
  font-size: 11.5px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.asst-issue-actions {
  display: flex;
  flex: none;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.asst-icon-button {
  width: 30px;
  height: 30px;
  border-color: transparent;
  border-radius: 8px;
  background: transparent;
  color: var(--text-muted);
}

.asst-icon-button:hover {
  background: var(--bg-hover);
  color: var(--text-strong);
}

.asst-offline {
  display: flex;
  flex: none;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px clamp(14px, 2.5vw, 32px);
  border-bottom: 1px solid var(--border);
  background: var(--tag-red-soft);
}

.asst-offline.is-public {
  background: var(--bg-subtle);
}

.asst-offline.is-public .asst-offline-icon {
  color: var(--accent);
}

.asst-offline-main {
  display: flex;
  min-width: 0;
  align-items: flex-start;
  gap: 9px;
}

.asst-offline-icon {
  display: grid;
  width: 28px;
  height: 28px;
  flex: none;
  place-items: center;
  border-radius: 8px;
  background: var(--bg-surface);
  color: var(--tag-red-text);
}

.asst-offline-main strong {
  display: block;
  color: var(--text-strong);
  font-size: 12.5px;
}

.asst-offline-main p {
  margin-top: 2px;
  color: var(--text);
  font-size: 11.5px;
}

.asst-offline-main code {
  display: inline-block;
  margin-top: 3px;
  color: var(--text-muted);
  font-family: var(--font-mono);
  font-size: 10.5px;
  overflow-wrap: anywhere;
}

.asst-offline-actions {
  display: flex;
  flex: none;
  align-items: center;
  gap: 7px;
  flex-wrap: wrap;
}

.asst-body {
  display: grid;
  width: 100%;
  min-height: 0;
  flex: 1;
  grid-template-columns: minmax(0, 1fr) 268px;
  gap: 14px;
  padding: 14px clamp(14px, 2.5vw, 32px) 18px;
}

.asst-chat {
  display: flex;
  min-width: 0;
  min-height: 0;
  flex-direction: column;
  overflow: hidden;
  border: 1px solid var(--border);
  border-radius: 14px;
  background: var(--bg-surface);
  box-shadow: var(--shadow-soft);
}

.asst-messages {
  display: flex;
  min-height: 0;
  flex: 1;
  flex-direction: column;
  gap: 22px;
  overflow-x: hidden;
  overflow-y: auto;
  padding: clamp(18px, 2.8vw, 34px);
  scroll-behavior: smooth;
}

.asst-loading,
.asst-history-state {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 7px;
  padding: 36px 16px;
  color: var(--text-muted);
  font-size: 12.5px;
  text-align: center;
}

.asst-empty {
  width: 100%;
  max-width: 610px;
  margin: auto;
  padding: 20px 0 30px;
  text-align: center;
}

.asst-empty-mark {
  display: grid;
  width: 44px;
  height: 44px;
  margin: 0 auto 14px;
  place-items: center;
  border: 1px solid var(--accent-soft);
  border-radius: 14px;
  background: var(--accent-soft);
  color: var(--accent);
}

.asst-empty h2 {
  color: var(--text-strong);
  font-family: 'Iowan Old Style', 'Songti SC', 'STSong', 'Noto Serif CJK SC', serif;
  font-size: clamp(22px, 2.8vw, 27px);
  font-weight: 650;
}

.asst-empty > p {
  max-width: 520px;
  margin: 9px auto 0;
  color: var(--text-muted);
  font-size: 12.5px;
  line-height: 1.7;
}

.asst-starters {
  display: flex;
  justify-content: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-top: 18px;
}

.asst-starters button {
  padding: 7px 11px;
  border: 1px solid var(--border);
  border-radius: 999px;
  background: var(--bg-subtle);
  color: var(--text);
  font-size: 11.5px;
  font-weight: 550;
}

.asst-starters button:hover {
  border-color: var(--accent);
  color: var(--accent);
}

.asst-empty .asst-empty-note {
  margin-top: 15px;
  color: var(--text-faint);
  font-size: 11px;
}

.asst-message {
  display: flex;
  min-width: 0;
  align-items: flex-start;
  gap: 10px;
}

.asst-message.role-user {
  justify-content: flex-end;
}

.asst-user-block {
  display: flex;
  max-width: min(78%, 720px);
  min-width: 0;
  flex-direction: column;
  align-items: flex-end;
  gap: 5px;
}

.asst-user-bubble {
  max-width: 100%;
  padding: 10px 13px;
  border: 1px solid var(--border);
  border-radius: 13px 13px 4px 13px;
  background: var(--bg-inline);
  color: var(--text-strong);
  font-size: 13px;
  line-height: 1.65;
  overflow-wrap: anywhere;
  white-space: pre-wrap;
}

.asst-message-images {
  display: flex;
  max-width: 100%;
  justify-content: flex-end;
  gap: 6px;
  flex-wrap: wrap;
}

.asst-message-images img {
  width: 92px;
  height: 92px;
  border: 1px solid var(--border);
  border-radius: 10px;
  object-fit: cover;
  background: var(--bg-subtle);
}

.asst-message-time {
  color: var(--text-faint);
  font-size: 10px;
  font-weight: 500;
}

.asst-avatar {
  display: grid;
  width: 27px;
  height: 27px;
  flex: none;
  place-items: center;
  border: 1px solid var(--accent-soft);
  border-radius: 9px;
  background: var(--accent-soft);
  color: var(--accent);
  font-family: 'Iowan Old Style', 'Songti SC', serif;
  font-size: 13px;
  font-weight: 700;
}

.asst-assistant-block {
  min-width: 0;
  max-width: min(100%, 780px);
  flex: 1;
}

.asst-message-head {
  display: flex;
  min-height: 26px;
  align-items: center;
  gap: 8px;
  margin-bottom: 3px;
}

.asst-message-head strong {
  color: var(--text-strong);
  font-size: 12px;
  font-weight: 700;
}

.asst-streaming-status {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: var(--accent);
  font-size: 10.5px;
  font-weight: 600;
}

.asst-reply {
  color: var(--text-strong);
  font-size: 13px;
  line-height: 1.7;
  overflow-wrap: anywhere;
}

.asst-reply :deep(> :first-child) {
  margin-top: 0;
}

.asst-reply :deep(> :last-child) {
  margin-bottom: 0;
}

.asst-reply :deep(pre) {
  max-width: 100%;
  overflow-x: auto;
}

.asst-reply :deep(.asst-md-link) {
  color: var(--accent);
  text-decoration: underline;
  text-decoration-color: var(--border-strong);
  text-underline-offset: 2px;
  cursor: default;
}

.asst-reply :deep(.asst-md-omitted) {
  display: inline-block;
  padding: 1px 6px;
  border: 1px dashed var(--border-strong);
  border-radius: 5px;
  color: var(--text-muted);
  font-size: 11px;
}

.asst-waiting {
  color: var(--text-faint);
  font-size: 12px;
}

.asst-think {
  margin: 4px 0 8px;
  padding: 7px 10px;
  border-left: 2px solid var(--border-strong);
  color: var(--text-muted);
  font-size: 11.5px;
}

.asst-think summary {
  cursor: pointer;
  color: var(--text-muted);
  font-size: 11px;
  font-weight: 600;
}

.asst-think .md-body {
  margin-top: 6px;
  font-size: 11.5px;
  line-height: 1.6;
}

.asst-tool-card {
  width: 100%;
  min-width: 0;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: var(--bg-subtle);
}

.asst-tool-card summary {
  display: flex;
  align-items: center;
  gap: 7px;
  padding: 9px 11px;
  cursor: pointer;
  color: var(--text);
  font-size: 11.5px;
  font-weight: 600;
  list-style: none;
}

.asst-tool-card summary::-webkit-details-marker {
  display: none;
}

.asst-tool-icon {
  display: grid;
  place-items: center;
  color: var(--accent);
}

.asst-tool-name {
  color: var(--text-strong);
  font-family: var(--font-mono);
  font-size: 11px;
}

.asst-tool-status {
  margin-left: auto;
  padding: 2px 6px;
  border-radius: 999px;
  background: var(--accent-soft);
  color: var(--accent);
  font-size: 10px;
}

.asst-tool-status.failed {
  background: var(--tag-red-soft);
  color: var(--tag-red-text);
}

.asst-tool-duration {
  color: var(--text-faint);
  font-size: 10px;
}

.asst-tool-body {
  display: grid;
  gap: 8px;
  padding: 0 11px 10px;
  border-top: 1px solid var(--border);
}

.asst-tool-body > div > span {
  display: block;
  padding-top: 8px;
  color: var(--text-faint);
  font-size: 10px;
  font-weight: 600;
}

.asst-tool-body pre {
  max-height: 220px;
  margin: 4px 0 0;
  padding: 8px 9px;
  overflow: auto;
  border-radius: 7px;
  background: var(--bg-surface);
  color: var(--text);
  font-family: var(--font-mono);
  font-size: 10.5px;
  line-height: 1.55;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.asst-message-error {
  display: flex;
  align-items: flex-start;
  gap: 7px;
  margin-top: 7px;
  padding: 8px 10px;
  border-radius: 8px;
  background: var(--tag-red-soft);
  color: var(--tag-red-text);
  font-size: 11.5px;
  line-height: 1.5;
}

.asst-message-error svg {
  flex: none;
  margin-top: 1px;
}

.asst-message-actions {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 8px;
  opacity: 0.72;
}

.asst-message:hover .asst-message-actions {
  opacity: 1;
}

.asst-message-actions button {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 4px 7px;
  border: 1px solid transparent;
  border-radius: 6px;
  background: transparent;
  color: var(--text-muted);
  font-size: 10.5px;
  font-weight: 550;
}

.asst-message-actions button:hover {
  border-color: var(--border);
  background: var(--bg-subtle);
  color: var(--text-strong);
}

.asst-composer-wrap {
  flex: none;
  padding: 10px 14px 10px;
  border-top: 1px solid var(--border);
  background: var(--bg-surface);
}

.asst-composer-alert,
.asst-stream-notice {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 8px;
  padding: 8px 10px;
  border-radius: 8px;
  background: var(--tag-red-soft);
  color: var(--tag-red-text);
  font-size: 11.5px;
  line-height: 1.45;
}

.asst-stream-notice {
  background: var(--accent-soft);
  color: var(--accent);
}

.asst-composer-alert > div {
  display: flex;
  flex: none;
  gap: 9px;
}

.asst-inline-link {
  flex: none;
  color: var(--accent);
  font-size: 11.5px;
  font-weight: 650;
  text-decoration: underline;
  text-underline-offset: 2px;
}

.asst-composer {
  padding: 9px 10px 8px;
  border: 1px solid var(--control-border);
  border-radius: 12px;
  background: var(--bg-subtle);
  transition: border-color 120ms ease, box-shadow 120ms ease;
}

.asst-composer:focus-within {
  border-color: var(--accent);
  box-shadow: 0 0 0 3px var(--accent-soft);
}

.asst-composer.disabled {
  opacity: 0.72;
}

.asst-pending-images {
  display: flex;
  gap: 7px;
  flex-wrap: wrap;
  padding: 1px 0 8px;
}

.asst-pending-image {
  position: relative;
  width: 58px;
  height: 58px;
}

.asst-pending-image img {
  width: 100%;
  height: 100%;
  border: 1px solid var(--border);
  border-radius: 8px;
  object-fit: cover;
}

.asst-pending-image button {
  position: absolute;
  top: -5px;
  right: -5px;
  display: grid;
  width: 19px;
  height: 19px;
  place-items: center;
  border: 1px solid var(--border);
  border-radius: 999px;
  background: var(--bg-surface);
  color: var(--text);
  box-shadow: var(--shadow-soft);
}

.asst-composer-input {
  display: block;
  width: 100%;
  min-height: 48px;
  max-height: 168px;
  padding: 3px 3px 5px;
  overflow-y: auto;
  border: 0;
  outline: none;
  background: transparent;
  color: var(--text-strong);
  font-family: inherit;
  font-size: 13.5px;
  line-height: 1.6;
  resize: none;
}

.asst-composer-input::placeholder {
  color: var(--text-faint);
}

.asst-composer-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.asst-composer-tools,
.asst-composer-actions {
  display: flex;
  min-width: 0;
  align-items: center;
  gap: 7px;
}

.asst-file-input {
  display: none;
}

.asst-tool-button {
  min-height: 29px;
  padding: 0 8px;
  border-color: transparent;
  border-radius: 7px;
  background: transparent;
  color: var(--text-muted);
  font-size: 11px;
}

.asst-composer-hint {
  color: var(--text-faint);
  font-size: 10.5px;
  white-space: nowrap;
}

.asst-local-note {
  color: var(--text-faint);
  font-size: 10px;
  white-space: nowrap;
}

.asst-send-button {
  min-height: 32px;
  padding: 0 12px;
  border-color: var(--accent);
  border-radius: 8px;
  background: var(--accent);
  color: var(--accent-contrast);
}

.asst-send-button:hover:not(:disabled) {
  border-color: var(--accent-hover);
  background: var(--accent-hover);
}

.asst-stop-button {
  border-color: var(--tag-red-soft);
  background: var(--tag-red-soft);
  color: var(--tag-red-text);
}

.asst-composer-disclaimer {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  margin-top: 7px;
  color: var(--text-faint);
  font-size: 10px;
  line-height: 1.45;
  text-align: center;
}

.asst-composer-disclaimer svg {
  flex: none;
}

.asst-rail {
  display: flex;
  min-height: 0;
  flex-direction: column;
  gap: 10px;
  overflow-y: auto;
  padding-right: 1px;
}

.asst-rail-card {
  padding: 13px 14px;
  border: 1px solid var(--border);
  border-radius: 12px;
  background: var(--bg-surface);
  box-shadow: var(--shadow-soft);
}

.asst-rail-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  color: var(--text-muted);
  font-size: 10.5px;
  font-weight: 650;
  letter-spacing: 0.04em;
}

.asst-rail-head svg {
  color: var(--accent);
}

.asst-rail-title {
  display: block;
  margin-top: 9px;
  color: var(--text-strong);
  font-size: 13px;
  font-weight: 650;
  line-height: 1.45;
}

.asst-rail-tags {
  display: flex;
  gap: 5px;
  flex-wrap: wrap;
  margin-top: 7px;
}

.asst-mini-tag {
  background: var(--bg-subtle);
  color: var(--text-muted);
}

.asst-rail-note {
  margin-top: 8px;
  color: var(--text-muted);
  font-size: 11.5px;
  line-height: 1.55;
  overflow-wrap: anywhere;
}

.asst-rail-actions {
  display: flex;
  gap: 11px;
  margin-top: 11px;
  padding-top: 9px;
  border-top: 1px solid var(--border);
}

.asst-rail-actions button {
  color: var(--accent);
  font-size: 11px;
  font-weight: 600;
}

.asst-redaction-note {
  margin-top: 8px;
  color: var(--text-faint);
  font-size: 10.5px;
  line-height: 1.45;
}

.asst-rail-state {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: var(--text-faint);
  font-size: 10px;
  font-weight: 550;
  letter-spacing: 0;
}

.asst-rail-state.is-online {
  color: var(--accent);
}

.asst-rail-state.is-offline {
  color: var(--danger);
}

.asst-meta-list {
  display: grid;
  gap: 7px;
  margin-top: 10px;
}

.asst-meta-list > div {
  display: grid;
  grid-template-columns: 50px minmax(0, 1fr);
  align-items: baseline;
  gap: 8px;
}

.asst-meta-list dt {
  color: var(--text-faint);
  font-size: 10.5px;
}

.asst-meta-list dd {
  overflow: hidden;
  color: var(--text);
  font-size: 11.5px;
  font-weight: 550;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.asst-rail-foot {
  margin-top: 10px;
  padding-top: 9px;
  border-top: 1px solid var(--border);
  color: var(--text-faint);
  font-size: 10.5px;
  line-height: 1.5;
}

.asst-boundary-card ul {
  display: grid;
  gap: 7px;
  margin: 10px 0 0;
  padding: 0;
  list-style: none;
}

.asst-boundary-card li {
  position: relative;
  padding-left: 11px;
  color: var(--text-muted);
  font-size: 11px;
  line-height: 1.55;
}

.asst-boundary-card li::before {
  position: absolute;
  top: 7px;
  left: 1px;
  width: 4px;
  height: 4px;
  border-radius: 999px;
  background: var(--accent);
  content: '';
}

.asst-dialog-copy {
  color: var(--text);
  font-size: 12.5px;
  line-height: 1.6;
}

.asst-dialog-copy > p {
  color: var(--text-muted);
  font-size: 12px;
}

.asst-dialog-copy code {
  padding: 1px 5px;
  border-radius: 5px;
  background: var(--bg-subtle);
  color: var(--text-strong);
  font-family: var(--font-mono);
  font-size: 11px;
}

.asst-field {
  display: grid;
  gap: 5px;
  margin-top: 11px;
  color: var(--text);
  font-size: 11.5px;
  font-weight: 550;
}

.asst-field input,
.asst-field select,
.asst-field textarea {
  width: 100%;
  border: 1px solid var(--control-border);
  border-radius: 8px;
  outline: none;
  background: var(--bg-surface);
  color: var(--text-strong);
  font-family: inherit;
  font-size: 12.5px;
}

.asst-field input,
.asst-field select {
  height: 37px;
  padding: 0 10px;
}

.asst-field input:focus,
.asst-field select:focus,
.asst-field textarea:focus {
  border-color: var(--accent);
  box-shadow: 0 0 0 3px var(--accent-soft);
}

.asst-field-help {
  margin-top: 7px;
  color: var(--text-faint);
  font-size: 10.5px;
  line-height: 1.5;
}

.asst-form-error {
  margin-top: 9px;
  padding: 8px 10px;
  border-radius: 8px;
  background: var(--tag-red-soft);
  color: var(--tag-red-text);
  font-size: 11.5px;
  line-height: 1.5;
}

.asst-context-summary {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 9px;
  flex-wrap: wrap;
  margin-bottom: 8px;
}

.asst-context-summary strong {
  color: var(--text-strong);
  font-size: 13px;
}

.asst-redact-badge {
  padding: 2px 7px;
  border-radius: 999px;
  background: var(--tag-orange-soft);
  color: var(--tag-orange-text);
  font-size: 10px;
  font-weight: 600;
}

.asst-redact-badge.is-plain {
  background: var(--bg-subtle);
  color: var(--text-muted);
}

.asst-textarea {
  display: block;
  width: 100%;
  min-height: 180px;
  margin-top: 10px;
  padding: 10px 11px;
  border: 1px solid var(--control-border);
  border-radius: 9px;
  outline: none;
  background: var(--bg-subtle);
  color: var(--text-strong);
  font-family: var(--font-mono);
  font-size: 11.5px;
  line-height: 1.65;
  resize: vertical;
}

.asst-textarea.is-compact {
  min-height: 0;
  margin-top: 0;
  font-family: inherit;
  font-size: 12.5px;
}

.asst-textarea:focus {
  border-color: var(--accent);
  box-shadow: 0 0 0 3px var(--accent-soft);
}

.asst-textarea-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 6px;
  color: var(--text-faint);
  font-size: 10.5px;
}

.asst-backfill-target {
  display: flex;
  align-items: baseline;
  gap: 7px;
  margin-top: 9px;
  padding: 8px 10px;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: var(--bg-subtle);
}

.asst-backfill-target span {
  flex: none;
  color: var(--text-faint);
  font-size: 10.5px;
}

.asst-backfill-target strong {
  min-width: 0;
  overflow: hidden;
  color: var(--text-strong);
  font-size: 12px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.asst-form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
  margin-top: 11px;
}

.asst-form-grid .asst-field {
  margin-top: 0;
}

.asst-span-2 {
  grid-column: span 2;
}

.asst-use-latest {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.asst-use-latest span {
  color: var(--text-faint);
  font-size: 10.5px;
}

.asst-confirm-line {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin-top: 12px;
  padding: 9px 10px;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: var(--bg-subtle);
  color: var(--text);
  font-size: 11.5px;
  line-height: 1.5;
}

.asst-confirm-line input {
  margin-top: 2px;
  accent-color: var(--accent);
}

.asst-history-list {
  display: grid;
  gap: 6px;
  max-height: 360px;
  margin-top: 10px;
  overflow-y: auto;
}

.asst-history-item {
  display: flex;
  width: 100%;
  min-width: 0;
  flex-direction: column;
  gap: 3px;
  padding: 9px 10px;
  border: 1px solid var(--border);
  border-radius: 9px;
  background: var(--bg-subtle);
  text-align: left;
}

.asst-history-item:hover,
.asst-history-item.active {
  border-color: var(--accent);
  background: var(--accent-soft);
}

.asst-history-title {
  overflow: hidden;
  color: var(--text-strong);
  font-size: 12px;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.asst-history-meta {
  color: var(--text-faint);
  font-size: 10.5px;
}

@media (max-width: 1120px) {
  .asst-body {
    grid-template-columns: minmax(0, 1fr);
  }

  .asst-rail {
    display: none;
  }
}

@media (max-width: 760px) {
  .asst-header {
    align-items: flex-start;
    flex-direction: column;
    gap: 7px;
    padding: 10px 12px;
  }

  .asst-title-copy p {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .asst-header-actions {
    width: 100%;
    justify-content: flex-start;
  }

  .asst-status-chip {
    margin-right: auto;
  }

  .asst-issue-bar {
    align-items: flex-start;
    flex-direction: column;
    padding: 8px 12px;
  }

  .asst-issue-title {
    max-width: calc(100vw - 100px);
  }

  .asst-issue-next {
    max-width: 100%;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .asst-issue-actions {
    width: 100%;
    gap: 4px;
  }

  .asst-issue-actions .asst-button {
    min-height: 30px;
    padding: 0 8px;
    font-size: 11px;
  }

  .asst-offline {
    align-items: flex-start;
    flex-direction: column;
    padding: 9px 12px;
  }

  .asst-body {
    padding: 8px 8px 10px;
  }

  .asst-messages {
    gap: 18px;
    padding: 18px 12px;
  }

  .asst-user-block {
    max-width: 90%;
  }

  .asst-composer-wrap {
    padding: 8px 8px 9px;
  }

  .asst-composer-foot {
    align-items: center;
  }

  .asst-composer-tools {
    width: auto;
  }

  .asst-composer-actions {
    width: auto;
    margin-left: auto;
  }

  .asst-composer-alert,
  .asst-stream-notice {
    align-items: flex-start;
    flex-direction: column;
  }

  .asst-form-grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .asst-span-2 {
    grid-column: auto;
  }
}

@media (max-width: 430px) {
  .asst-title-line h1 {
    font-size: 18px;
  }

  .asst-local-tag {
    font-size: 10px;
  }

  .asst-header-actions .asst-button {
    padding: 0 8px;
    font-size: 11px;
  }

  .asst-composer-hint {
    display: none;
  }

  .asst-issue-actions .asst-button {
    gap: 4px;
    padding: 0 6px;
    font-size: 10.5px;
  }

  .asst-issue-actions {
    gap: 3px;
  }

  .asst-issue-next {
    width: 100%;
  }

  .asst-message-images img {
    width: 74px;
    height: 74px;
  }

  .asst-reply {
    font-size: 12.5px;
  }
}
</style>
