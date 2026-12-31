<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  AlertTriangle,
  ArrowLeft,
  CalendarDays,
  ChevronRight,
  ClipboardList,
  FileText,
  Folder,
  LoaderCircle,
  MessageSquareText,
  Plus,
  RefreshCw,
  Send,
  Sparkles,
  X,
} from 'lucide-vue-next'
import { useStewardStore } from '@/stores/steward'
import { isExplicitDraftConfirmation } from './confirm-intent'
import type { StewardCard, StewardMessage } from './types'
import StewardDraftCard from './StewardDraftCard.vue'

const props = defineProps<{ context: 'drawer' | 'page' }>()

const route = useRoute()
const router = useRouter()
const store = useStewardStore()

const input = ref('')
const logRef = ref<HTMLElement | null>(null)
const inputRef = ref<HTMLTextAreaElement | null>(null)

const busy = computed(() => (
  store.currentMessages.some((message) => message.status === 'loading')
  || store.currentDraftState?.status === 'confirming'
))
const composerDisabled = computed(() => store.gatewayState !== 'online' || busy.value)
const connectionText = computed(() => {
  if (store.gatewayState === 'online') {
    const prefix = store.gatewayMode === 'cloud-steward' ? '云端模型' : '本机模型'
    return `${prefix} · ${store.gatewayModel || '受信网关'}`
  }
  if (store.gatewayState === 'checking') return '正在检查模型通道…'
  if (store.gatewayUnconfigured) return '模型服务未配置'
  if (store.gatewayState === 'offline') return '模型通道未连接'
  return '本机受限助手'
})

const quickPrompts = computed(() => [
  '今天要跟进什么？',
  '有哪些未解决问题？',
  '有哪些需求？',
  '帮我记一条待办，明天整理笔记',
])

const placeholder = computed(() => {
  if (store.gatewayUnconfigured) return '请在本机打开 https://127.0.0.1:18443/steward 使用 AI 管家'
  if (store.gatewayState === 'offline') return '本机工作台助手未连接，请先重试连接'
  if (store.gatewayState !== 'online') return '正在检查工作台助手连接…'
  return '问当前范围，或说“记个问题：…”“明天跟进第二个”'
})

const focusKindLabel = computed(() => {
  const kind = store.focusContext?.kind
  const map: Record<string, string> = {
    issue: '问题',
    requirement: '需求',
    task: '任务',
    standalone: '待办',
    project: '项目',
  }
  return kind ? map[kind] || kind : ''
})
const focusTitle = computed(() => {
  const focus = store.focusContext
  if (!focus) return ''
  return focus.title || `${focusKindLabel.value} #${focus.id}`
})

function kindLabel(kind: string): string {
  const map: Record<string, string> = {
    issue: '问题',
    requirement: '需求',
    task: '任务',
    standalone: '待办',
    project: '项目',
  }
  return map[kind] || kind
}

function toneClass(tone?: string): string {
  if (tone === 'success') return 'tone-success'
  if (tone === 'warn') return 'tone-warn'
  if (tone === 'accent') return 'tone-accent'
  return 'tone-neutral'
}

function scrollToBottom(): void {
  void nextTick(() => {
    const el = logRef.value
    if (el) el.scrollTop = el.scrollHeight
  })
}

function selectScope(event: Event): void {
  const select = event.target as HTMLSelectElement
  const ok = store.selectScope(select.value, true)
  if (!ok) select.value = store.scopeKey
}

async function submitInput(): Promise<void> {
  if (composerDisabled.value || busy.value) return
  const text = input.value.trim()
  if (!text) return
  if (store.blockingDraft && isExplicitDraftConfirmation(text)) {
    const confirmed = await store.confirmDraft(text)
    if (confirmed) input.value = ''
    return
  }
  const ok = await store.send(text)
  if (ok) input.value = ''
}

function onComposerKeydown(event: KeyboardEvent): void {
  if (event.key !== 'Enter' || event.shiftKey || event.isComposing) return
  event.preventDefault()
  void submitInput()
}

async function sendPrompt(text: string): Promise<void> {
  if (composerDisabled.value || busy.value) return
  await store.send(text)
}

function openRecord(card: StewardCard): void {
  store.navigate(router, card.href, card)
}

function openFocusRecord(): void {
  const focus = store.focusContext
  if (!focus?.href) return
  store.navigate(router, focus.href, focus)
}

function handoffIssue(issue: StewardCard): void {
  store.handoffIssue(router, issue.id)
}

function handoffIssueById(issueId: number): void {
  store.handoffIssue(router, issueId)
}

function issueCards(message: StewardMessage): StewardCard[] {
  if (!message.response) return []
  return message.response.cards.filter((card) => card.kind === 'issue')
}

function cardIcon(card: StewardCard) {
  if (card.kind === 'issue') return Sparkles
  if (card.kind === 'requirement') return ClipboardList
  if (card.kind === 'project') return Folder
  if (card.kind === 'task') return CalendarDays
  return FileText
}

onMounted(() => {
  void store.checkGateway()
  if (props.context === 'page') {
    void nextTick(() => inputRef.value?.focus())
  }
  scrollToBottom()
})

watch(
  () => store.scopeKey,
  () => scrollToBottom(),
)
watch(
  () => store.currentMessages.length,
  () => scrollToBottom(),
)
watch(
  () => store.currentMessages.some((message) => message.status === 'loading'),
  () => scrollToBottom(),
)
watch(
  () => `${store.currentDraftState?.draft.draftId || ''}:${store.currentDraftState?.status || ''}`,
  () => scrollToBottom(),
)
</script>

<template>
  <section class="st-root" :class="`st-${context}`" aria-label="工作台助手">
    <header class="st-header">
      <div class="st-title">
        <span class="st-brand" aria-hidden="true">
          <MessageSquareText :size="18" />
        </span>
        <div class="st-title-copy">
          <h1>工作台助手</h1>
          <p>
            <span class="st-status-dot" :class="store.gatewayState" />
            <span class="st-connection-text">{{ connectionText }}</span>
          </p>
        </div>
      </div>
      <div class="st-head-actions">
        <button
          type="button"
          class="st-head-btn"
          title="新对话"
          aria-label="开始新对话"
          :disabled="Boolean(store.blockingDraft) || busy"
          @click="store.newConversation()"
        >
          <Plus :size="16" />
        </button>
        <button
          v-if="context === 'drawer'"
          type="button"
          class="st-head-btn"
          title="在独立页面打开"
          aria-label="在独立页面打开工作台助手"
          @click="store.openPage(router)"
        >
          <ArrowLeft :size="16" class="rotate-180" />
        </button>
        <button
          v-if="context === 'page'"
          type="button"
          class="st-head-btn st-back-btn"
          @click="store.returnFromPage(router)"
        >
          <ArrowLeft :size="15" />返回
        </button>
        <button
          v-if="context === 'drawer'"
          type="button"
          class="st-head-btn"
          title="关闭"
          aria-label="关闭工作台助手"
          @click="store.closeDrawer()"
        >
          <X :size="17" />
        </button>
      </div>
    </header>

    <div class="st-scope-bar">
      <label for="steward-scope">当前范围：</label>
      <select
        id="steward-scope"
        :value="store.scopeKey"
        aria-label="工作台助手范围"
        @change="selectScope"
      >
        <option
          v-for="option in store.scopeOptions"
          :key="option.key"
          :value="option.key"
        >
          {{ option.label }}
        </option>
      </select>
      <span class="st-scope-hint">{{ store.scopeProjectId !== null ? '只查本项目' : '含无项目任务' }}</span>
    </div>
    <div
      v-if="store.focusContext"
      class="st-focus-bar"
      role="status"
      aria-live="polite"
    >
      <span class="st-focus-label">正在关注</span>
      <button
        v-if="store.focusContext.href"
        type="button"
        class="st-focus-link"
        :title="`打开${focusKindLabel}「${focusTitle}」`"
        @click="openFocusRecord"
      >
        <span>{{ focusKindLabel }}「{{ focusTitle }}」</span>
        <ChevronRight :size="13" />
      </button>
      <strong v-else class="st-focus-static">{{ focusKindLabel }}「{{ focusTitle }}」</strong>
      <button
        type="button"
        class="st-focus-clear"
        aria-label="清除当前关注记录"
        @click="store.clearFocus()"
      >
        清除关注
      </button>
    </div>

    <p v-if="store.routeScopeNotice" class="st-banner st-banner-warn" role="status">
      <AlertTriangle :size="15" />{{ store.routeScopeNotice }}
    </p>
    <p v-if="store.scopeNotice" class="st-banner st-banner-warn" role="alert">
      <AlertTriangle :size="15" />{{ store.scopeNotice }}
      <button type="button" aria-label="关闭提示" @click="store.scopeNotice = ''">
        <X :size="13" />
      </button>
    </p>
    <p v-if="store.handoffNotice" class="st-banner st-banner-warn" role="status">
      <AlertTriangle :size="15" />
      <span>{{ store.handoffNotice }}</span>
      <button type="button" aria-label="关闭提示" @click="store.clearHandoffNotice()">
        <X :size="13" />
      </button>
    </p>

    <div
      v-if="store.gatewayState === 'offline' && store.gatewayUnconfigured"
      class="st-banner st-banner-warn"
      role="status"
    >
      <AlertTriangle :size="15" />
      <span>{{ store.gatewayError }}</span>
      <button type="button" aria-label="重新检查模型配置" @click="store.checkGateway()">
        <RefreshCw :size="13" />
      </button>
    </div>
    <div v-else-if="store.gatewayState === 'offline'" class="st-offline" role="alert">
      <span>
        <AlertTriangle :size="16" />
        <span>
          <strong>本机工作台助手未连接</strong>
          <small>{{ store.gatewayError || '请确认本机受限网关与 Magpie 服务已启动。当前工作台其他页面不受影响。' }}</small>
        </span>
      </span>
      <button type="button" class="st-btn" @click="store.checkGateway()">
        <RefreshCw :size="13" />重试连接
      </button>
    </div>

    <div ref="logRef" class="st-log" aria-live="polite">
      <div v-if="!store.currentMessages.length" class="st-empty">
        <span class="st-empty-mark" aria-hidden="true">
          <Sparkles :size="21" />
        </span>
        <h2>在「{{ store.scopeLabel }}」里继续</h2>
        <p>可以直接查问题、需求与待办；新增内容会先变成可修改草稿，确认后才写入。</p>
        <div class="st-quick-list">
          <button
            v-for="prompt in quickPrompts"
            :key="prompt"
            type="button"
            class="st-quick"
            :disabled="composerDisabled"
            @click="sendPrompt(prompt)"
          >
            {{ prompt }}
          </button>
        </div>
      </div>

      <article
        v-for="message in store.currentMessages"
        :key="message.id"
        class="st-message"
        :class="message.role"
      >
        <template v-if="message.role === 'user'">
          <div class="st-user-bubble">{{ message.text }}</div>
        </template>
        <template v-else>
          <span class="st-avatar" aria-hidden="true">
            <Sparkles :size="14" />
          </span>
          <div class="st-answer">
            <div v-if="message.status === 'loading'" class="st-thinking">
              <LoaderCircle :size="15" class="st-spin" />
              <span>正在理解范围，并通过当前权限核对记录…</span>
            </div>
            <div v-else-if="message.status === 'error'" class="st-error-box" role="alert">
              <span>
                <AlertTriangle :size="15" />
                <span>{{ message.error || '工作台助手暂时不可用，请稍后重试。' }}</span>
              </span>
              <button
                v-if="message.retryText"
                type="button"
                class="st-btn"
                :disabled="store.gatewayState === 'checking'"
                @click="store.retryMessage(message.id)"
              >
                <RefreshCw :size="13" />重试
              </button>
            </div>
            <template v-else-if="message.response">
              <p class="st-reply">{{ message.response.reply }}</p>
              <p v-if="message.response.notice" class="st-notice">{{ message.response.notice }}</p>
              <div v-if="message.response.counts.length" class="st-counts">
                <span v-for="count in message.response.counts" :key="count.label">
                  {{ count.label }} <b>{{ count.value }}</b>
                </span>
              </div>
              <div v-if="message.response.cards.length" class="st-records">
                <div
                  v-for="card in message.response.cards"
                  :key="`${card.kind}:${card.id}`"
                  class="st-record"
                >
                  <button type="button" class="st-record-main" @click="openRecord(card)">
                    <span class="st-record-icon">
                      <component :is="cardIcon(card)" :size="14" />
                    </span>
                    <span class="st-record-copy">
                      <span class="st-record-top">
                        <small>{{ kindLabel(card.kind) }}</small>
                        <span v-if="card.status" class="st-tone" :class="toneClass(card.statusTone)">
                          {{ card.status }}
                        </span>
                      </span>
                      <strong>{{ card.title }}</strong>
                      <small v-if="card.meta" class="st-record-meta">{{ card.meta }}</small>
                    </span>
                    <ChevronRight :size="15" class="st-record-arrow" />
                  </button>
                  <button
                    v-if="card.kind === 'issue'"
                    type="button"
                    class="st-record-side"
                    title="交给排查助手"
                    @click="handoffIssue(card)"
                  >
                    交给排查
                  </button>
                </div>
              </div>
              <div v-if="message.response.handoff" class="st-handoff">
                <button
                  type="button"
                  class="st-btn st-btn-primary"
                  @click="handoffIssueById(message.response!.handoff!.issueId)"
                >
                  <Sparkles :size="14" />在排查助手中打开
                </button>
                <span>发送前仍需你确认脱敏摘要</span>
              </div>
              <div v-else-if="issueCards(message).length === 1 && message.response.mode !== 'draft'" class="st-handoff">
                <button
                  type="button"
                  class="st-btn"
                  @click="handoffIssue(issueCards(message)[0])"
                >
                  <Sparkles :size="14" />把这个问题交给排查助手
                </button>
                <span>只带入脱敏上下文，发送由你确认</span>
              </div>
              <div v-if="message.response.sources.length" class="st-sources">
                <span>来源</span>
                <span v-for="source in message.response.sources" :key="`${source.label}:${source.api}`">
                  {{ source.label }} {{ source.count }}
                </span>
              </div>
            </template>
          </div>
        </template>
      </article>
    </div>

    <StewardDraftCard />

    <form class="st-composer" @submit.prevent="submitInput">
      <div class="st-input-box" :class="{ disabled: composerDisabled }">
        <textarea
          ref="inputRef"
          v-model="input"
          rows="2"
          maxlength="1000"
          :placeholder="placeholder"
          aria-label="给工作台助手发消息"
          :disabled="composerDisabled"
          @keydown="onComposerKeydown"
        />
        <button
          type="submit"
          class="st-send"
          aria-label="发送"
          title="发送"
          :disabled="composerDisabled || !input.trim()"
        >
          <LoaderCircle v-if="busy" :size="17" class="st-spin" />
          <Send v-else :size="16" />
        </button>
      </div>
      <div class="st-composer-foot">
        <span>查询按当前权限读取；新增先确认后写入</span>
        <span>Enter 发送 · Shift+Enter 换行</span>
      </div>
    </form>
  </section>
</template>

<style scoped>
.st-root {
  display: flex;
  width: 100%;
  height: 100%;
  min-width: 0;
  min-height: 0;
  flex-direction: column;
  background: var(--bg-surface);
  color: var(--text);
}
.st-header {
  display: flex;
  flex: none;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  min-height: 58px;
  padding: 10px 14px 8px 16px;
  border-bottom: 1px solid var(--border);
  background: var(--bg-surface);
}
.st-title {
  display: flex;
  min-width: 0;
  align-items: center;
  gap: 9px;
}
.st-brand {
  display: grid;
  width: 32px;
  height: 32px;
  flex: none;
  place-items: center;
  border-radius: 9px;
  background: var(--accent);
  color: var(--accent-contrast);
}
.st-title-copy {
  min-width: 0;
}
.st-title-copy h1 {
  margin: 0;
  color: var(--text-strong);
  font-size: 14px;
  font-weight: 700;
  letter-spacing: 0.01em;
}
.st-title-copy p {
  display: flex;
  align-items: center;
  gap: 5px;
  margin: 2px 0 0;
  overflow: hidden;
  color: var(--text-muted);
  font-size: 10.5px;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.st-connection-text {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.st-status-dot {
  width: 6px;
  height: 6px;
  flex: none;
  border-radius: 999px;
  background: var(--text-faint);
}
.st-status-dot.online {
  background: var(--success);
}
.st-status-dot.offline {
  background: var(--danger);
}
.st-head-actions {
  display: flex;
  flex: none;
  align-items: center;
  gap: 4px;
}
.st-head-btn {
  display: inline-flex;
  height: 31px;
  min-width: 31px;
  align-items: center;
  justify-content: center;
  gap: 4px;
  padding: 0 7px;
  border: 1px solid transparent;
  border-radius: 8px;
  color: var(--text-muted);
  font-size: 11.5px;
  font-weight: 600;
}
.st-head-btn:hover:not(:disabled) {
  border-color: var(--border);
  background: var(--bg-subtle);
  color: var(--text-strong);
}
.st-head-btn:disabled {
  cursor: not-allowed;
  opacity: 0.4;
}
.st-back-btn {
  border-color: var(--border);
}
.st-scope-bar {
  display: flex;
  flex: none;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  min-height: 42px;
  padding: 6px 14px;
  border-bottom: 1px solid var(--border);
  background: var(--bg-subtle);
}
.st-scope-bar label {
  flex: none;
  color: var(--text-muted);
  font-size: 11px;
  font-weight: 600;
}
.st-scope-bar select {
  min-width: 0;
  flex: 1 1 150px;
  max-width: 280px;
  height: 28px;
  padding: 0 24px 0 8px;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: var(--bg-surface);
  color: var(--text-strong);
  font-size: 12px;
  font-weight: 600;
}
.st-scope-hint {
  margin-left: auto;
  color: var(--text-faint);
  font-size: 10.5px;
  white-space: nowrap;
}
.st-focus-bar {
  display: flex;
  flex: none;
  flex-wrap: wrap;
  align-items: center;
  gap: 3px 7px;
  min-height: 34px;
  padding: 5px 14px;
  border-bottom: 1px solid var(--border);
  background: color-mix(in srgb, var(--accent) 6%, var(--bg-surface));
  color: var(--text-muted);
  font-size: 11px;
}
.st-focus-label {
  flex: none;
  font-weight: 600;
  white-space: nowrap;
}
.st-focus-link,
.st-focus-static {
  min-width: 0;
  color: var(--text-strong);
  font-size: 11px;
  font-weight: 600;
}
.st-focus-link {
  display: inline-flex;
  flex: 0 1 auto;
  align-items: center;
  gap: 1px;
  padding: 2px 3px;
  border-radius: 5px;
}
.st-focus-link:hover {
  background: var(--accent-soft);
  color: var(--accent);
}
.st-focus-link span,
.st-focus-static {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.st-focus-clear {
  flex: none;
  margin-left: auto;
  padding: 3px 5px;
  color: var(--text-muted);
  font-size: 10.5px;
  font-weight: 600;
  white-space: nowrap;
}
.st-focus-clear:hover {
  color: var(--text-strong);
  text-decoration: underline;
}
.st-banner {
  display: flex;
  flex: none;
  align-items: flex-start;
  gap: 6px;
  margin: 8px 14px 0;
  padding: 8px 9px;
  border-radius: 8px;
  font-size: 11.5px;
  line-height: 1.5;
}
.st-banner-warn {
  background: color-mix(in srgb, var(--warning) 11%, transparent);
  color: var(--warning);
}
.st-banner svg {
  flex: none;
  margin-top: 1px;
}
.st-banner button {
  margin-left: auto;
  color: inherit;
}
.st-offline {
  display: flex;
  flex: none;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin: 9px 14px 0;
  padding: 10px;
  border: 1px solid color-mix(in srgb, var(--danger) 30%, var(--border));
  border-radius: 10px;
  background: color-mix(in srgb, var(--danger) 7%, var(--bg-surface));
  color: var(--danger);
}
.st-offline > span {
  display: flex;
  min-width: 0;
  align-items: flex-start;
  gap: 7px;
}
.st-offline svg {
  flex: none;
  margin-top: 1px;
}
.st-offline strong,
.st-offline small {
  display: block;
}
.st-offline strong {
  font-size: 12px;
}
.st-offline small {
  margin-top: 2px;
  color: var(--text-muted);
  font-size: 11px;
  line-height: 1.45;
}
.st-log {
  min-height: 0;
  flex: 1;
  overflow-y: auto;
  overscroll-behavior: contain;
  padding: 16px 16px 10px;
  scrollbar-width: thin;
}
.st-empty {
  max-width: 540px;
  margin: 12vh auto 0;
  padding: 0 8px;
  text-align: center;
}
.st-empty-mark {
  display: inline-grid;
  width: 42px;
  height: 42px;
  place-items: center;
  border: 1px solid var(--border);
  border-radius: 12px;
  background: var(--accent-soft);
  color: var(--accent);
}
.st-empty h2 {
  margin: 12px 0 5px;
  color: var(--text-strong);
  font-size: 17px;
  font-weight: 680;
  overflow-wrap: anywhere;
}
.st-empty > p {
  margin: 0;
  color: var(--text-muted);
  font-size: 12.5px;
  line-height: 1.6;
}
.st-quick-list {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 6px;
  margin-top: 15px;
}
.st-quick {
  padding: 5px 9px;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: var(--bg-surface);
  color: var(--text);
  font-size: 11.5px;
}
.st-quick:hover:not(:disabled) {
  border-color: var(--border-strong);
  background: var(--bg-subtle);
  color: var(--text-strong);
}
.st-quick:disabled {
  cursor: not-allowed;
  opacity: 0.5;
}
.st-message {
  max-width: 760px;
  margin: 0 auto 17px;
}
.st-message:last-child {
  margin-bottom: 0;
}
.st-message.user {
  display: flex;
  justify-content: flex-end;
}
.st-user-bubble {
  max-width: min(88%, 560px);
  padding: 9px 12px;
  border-radius: 13px 13px 4px 13px;
  background: var(--accent-soft);
  color: var(--text-strong);
  font-size: 13px;
  line-height: 1.55;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
.st-message.assistant {
  display: flex;
  align-items: flex-start;
  gap: 9px;
}
.st-avatar {
  display: grid;
  width: 25px;
  height: 25px;
  flex: none;
  place-items: center;
  margin-top: 1px;
  border-radius: 8px;
  background: var(--accent);
  color: var(--accent-contrast);
}
.st-answer {
  min-width: 0;
  flex: 1;
}
.st-reply {
  margin: 0;
  color: var(--text-strong);
  font-size: 13.5px;
  line-height: 1.68;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
.st-thinking,
.st-error-box {
  display: flex;
  align-items: center;
  gap: 7px;
  color: var(--text-muted);
  font-size: 12.5px;
  line-height: 1.5;
}
.st-thinking {
  min-height: 25px;
}
.st-error-box {
  flex-wrap: wrap;
  justify-content: space-between;
  padding: 9px 10px;
  border: 1px solid color-mix(in srgb, var(--danger) 28%, var(--border));
  border-radius: 9px;
  background: color-mix(in srgb, var(--danger) 6%, transparent);
  color: var(--danger);
}
.st-error-box > span {
  display: flex;
  min-width: 0;
  align-items: flex-start;
  gap: 6px;
  flex: 1;
}
.st-error-box svg {
  flex: none;
  margin-top: 1px;
}
.st-notice {
  margin: 6px 0 0;
  color: var(--warning);
  font-size: 11.5px;
}
.st-counts {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
  margin-top: 8px;
}
.st-counts span {
  padding: 3px 7px;
  border-radius: 6px;
  background: var(--bg-subtle);
  color: var(--text-muted);
  font-size: 11px;
}
.st-counts b {
  margin-left: 2px;
  color: var(--text-strong);
  font-weight: 650;
}
.st-records {
  display: grid;
  gap: 5px;
  margin-top: 9px;
}
.st-record {
  display: flex;
  align-items: stretch;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: var(--bg-surface);
  overflow: hidden;
}
.st-record-main {
  display: flex;
  min-width: 0;
  flex: 1;
  align-items: center;
  gap: 9px;
  padding: 8px 9px;
  text-align: left;
}
.st-record-main:hover {
  background: var(--bg-subtle);
}
.st-record-icon {
  display: grid;
  width: 27px;
  height: 27px;
  flex: none;
  place-items: center;
  border-radius: 8px;
  background: var(--bg-subtle);
  color: var(--text-muted);
}
.st-record-copy {
  display: flex;
  min-width: 0;
  flex: 1;
  flex-direction: column;
  gap: 2px;
}
.st-record-top {
  display: flex;
  align-items: center;
  gap: 6px;
}
.st-record-top small {
  color: var(--text-faint);
  font-size: 10px;
  font-weight: 600;
}
.st-record-copy strong {
  overflow: hidden;
  color: var(--text-strong);
  font-size: 12.5px;
  font-weight: 620;
  line-height: 1.4;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.st-record-meta {
  color: var(--text-muted);
  font-size: 10.5px;
  line-height: 1.35;
}
.st-record-arrow {
  flex: none;
  color: var(--text-faint);
}
.st-record-side {
  flex: none;
  padding: 0 9px;
  border-left: 1px solid var(--border);
  color: var(--text-muted);
  font-size: 11px;
  font-weight: 600;
  white-space: nowrap;
}
.st-record-side:hover {
  background: var(--accent-soft);
  color: var(--accent);
}
.st-tone {
  padding: 1px 6px;
  border-radius: 5px;
  font-size: 10px;
  font-weight: 600;
  white-space: nowrap;
}
.tone-neutral {
  background: var(--tag-gray-soft);
  color: var(--tag-gray-text);
}
.tone-accent {
  background: var(--accent-soft);
  color: var(--accent);
}
.tone-success {
  background: var(--tag-green-soft);
  color: var(--tag-green-text);
}
.tone-warn {
  background: var(--tag-orange-soft);
  color: var(--tag-orange-text);
}
.st-handoff {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 7px;
  margin-top: 9px;
}
.st-handoff > span {
  color: var(--text-faint);
  font-size: 10.5px;
}
.st-sources {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 9px;
  margin-top: 9px;
  color: var(--text-faint);
  font-size: 10.5px;
}
.st-sources > span:first-child {
  color: var(--text-muted);
  font-weight: 600;
}
.st-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  min-height: 31px;
  padding: 0 10px;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: var(--bg-surface);
  color: var(--text);
  font-size: 12px;
  font-weight: 600;
}
.st-btn:hover:not(:disabled) {
  border-color: var(--border-strong);
  color: var(--text-strong);
}
.st-btn:disabled {
  cursor: not-allowed;
  opacity: 0.5;
}
.st-btn-primary {
  border-color: var(--accent);
  background: var(--accent);
  color: var(--accent-contrast);
}
.st-btn-primary:hover:not(:disabled) {
  border-color: var(--accent-hover);
  background: var(--accent-hover);
  color: var(--accent-contrast);
}
.st-composer {
  flex: none;
  padding: 8px 14px 12px;
  border-top: 1px solid var(--border);
  background: var(--bg-surface);
}
.st-input-box {
  display: flex;
  align-items: flex-end;
  gap: 7px;
  padding: 7px 8px 7px 10px;
  border: 1px solid var(--border-strong);
  border-radius: 11px;
  background: var(--bg-surface);
  transition: border-color 120ms ease, box-shadow 120ms ease;
}
.st-input-box:focus-within {
  border-color: var(--accent);
  box-shadow: 0 0 0 3px color-mix(in srgb, var(--accent) 12%, transparent);
}
.st-input-box.disabled {
  background: var(--bg-subtle);
  border-color: var(--border);
}
.st-input-box textarea {
  min-width: 0;
  flex: 1;
  max-height: 132px;
  padding: 2px 0;
  border: 0;
  outline: 0;
  background: transparent;
  color: var(--text-strong);
  font: inherit;
  font-size: 13px;
  line-height: 1.5;
  resize: none;
}
.st-input-box textarea::placeholder {
  color: var(--text-faint);
}
.st-send {
  display: grid;
  width: 31px;
  height: 31px;
  flex: none;
  place-items: center;
  border-radius: 8px;
  background: var(--accent);
  color: var(--accent-contrast);
}
.st-send:hover:not(:disabled) {
  background: var(--accent-hover);
}
.st-send:disabled {
  cursor: not-allowed;
  opacity: 0.38;
}
.st-composer-foot {
  display: flex;
  justify-content: space-between;
  gap: 8px;
  margin-top: 5px;
  color: var(--text-faint);
  font-size: 9.5px;
  line-height: 1.4;
}
.st-spin {
  animation: spin 0.8s linear infinite;
}
@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}
.st-page .st-header {
  min-height: 66px;
  padding: 12px 20px;
}
.st-page .st-scope-bar {
  padding-inline: 20px;
}
.st-page .st-focus-bar {
  padding-inline: 20px;
}
.st-page .st-log {
  padding: 24px 28px 14px;
}
.st-page .st-composer {
  padding: 12px 20px 16px;
}
.st-page .st-empty {
  margin-top: 8vh;
}
.st-drawer {
  width: 100%;
  max-width: 460px;
}
@media (max-width: 640px) {
  .st-root.st-drawer {
    max-width: none;
  }
  .st-header {
    min-height: 54px;
    padding-inline: 12px;
  }
  .st-scope-bar {
    padding-inline: 12px;
  }
  .st-focus-bar {
    padding-inline: 12px;
  }
  .st-scope-hint {
    display: none;
  }
  .st-log {
    padding: 13px 12px 8px;
  }
  .st-empty {
    margin-top: 5vh;
  }
  .st-composer {
    padding: 7px 10px 10px;
  }
  .st-composer-foot span:first-child {
    display: none;
  }
  .st-composer-foot {
    justify-content: flex-end;
  }
  .st-record-copy strong {
    white-space: normal;
  }
  .st-record-side {
    padding-inline: 7px;
  }
  .st-page .st-log {
    padding: 16px 12px 10px;
  }
  .st-page .st-header,
  .st-page .st-scope-bar,
  .st-page .st-focus-bar,
  .st-page .st-composer {
    padding-inline: 12px;
  }
}
</style>
