<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import {
  AlertTriangle,
  CalendarDays,
  Check,
  ChevronRight,
  CircleCheck,
  FileText,
  LoaderCircle,
  Pencil,
  Sparkles,
  X,
} from 'lucide-vue-next'
import { useProjectStore } from '@/entities/project/store'
import { useStewardStore } from '@/stores/steward'
import type { StewardCard } from './types'

const router = useRouter()
const projectStore = useProjectStore()
const store = useStewardStore()

const editing = ref(false)
const editTitle = ref('')
const editDetails = ref('')
const editProjectId = ref<number | null>(null)
const editRelatedKey = ref('')
const editDueMode = ref<'today' | 'tomorrow' | 'unscheduled' | 'custom'>('today')
const editCustomDate = ref('')
const editCategory = ref('')
const editError = ref('')

const state = computed(() => store.currentDraftState)
const draft = computed(() => state.value?.draft || null)
const isTodo = computed(() => draft.value?.kind === 'todo')
const lockedScope = computed(() => store.scopeProjectId !== null)

function shanghaiDate(offsetDays = 0): string {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Shanghai',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).formatToParts(new Date(Date.now() + offsetDays * 86_400_000))
  const part = (type: string) => parts.find((item) => item.type === type)?.value || ''
  return `${part('year')}-${part('month')}-${part('day')}`
}

const todayText = computed(() => shanghaiDate(0))
const tomorrowText = computed(() => shanghaiDate(1))

const kindLabel = computed(() => (isTodo.value ? '新增待办' : '新增问题'))
const statusLabel = computed(() => {
  switch (state.value?.status) {
    case 'pending':
      return '等待确认'
    case 'confirming':
      return '正在写入'
    case 'failed':
      return '写入未确认'
    case 'confirmed':
      return '已写入'
    case 'cancelled':
      return '已取消'
    default:
      return ''
  }
})

const projectOptions = computed(() => {
  const rows = projectStore.active.map((project) => ({
    id: Number(project.id),
    name: project.name,
  }))
  const id = draft.value?.projectId
  if (id !== null && id !== undefined && !rows.some((row) => row.id === id)) {
    rows.push({ id, name: draft.value?.projectName || '当前项目' })
  }
  return rows
})

const allowedRelatedKinds = computed(() => (
  isTodo.value ? new Set(['issue', 'requirement', 'task']) : new Set(['requirement', 'task'])
))

const relatedOptions = computed<StewardCard[]>(() => {
  const map = new Map<string, StewardCard>()
  for (const message of store.currentMessages) {
    for (const card of message.response?.cards || []) {
      if (!allowedRelatedKinds.value.has(card.kind)) continue
      if (lockedScope.value && card.projectId !== store.scopeProjectId) continue
      if (draft.value?.projectId != null && card.projectId != null
        && card.projectId !== draft.value.projectId && editing.value) continue
      map.set(`${card.kind}:${card.id}`, card)
    }
  }
  const related = draft.value?.related
  if (related && allowedRelatedKinds.value.has(related.kind)) {
    const key = `${related.kind}:${related.id}`
    if (!map.has(key)) {
      map.set(key, {
        kind: related.kind,
        id: related.id,
        title: related.title,
        href: related.href,
        projectId: draft.value?.projectId ?? null,
        meta: '关联记录',
      })
    }
  }
  return [...map.values()]
})

const dueLabel = computed(() => {
  const value = draft.value?.dueDate
  if (!isTodo.value) return ''
  if (!value) return '未安排'
  if (value === todayText.value) return '今天'
  if (value === tomorrowText.value) return '明天'
  return value
})

const categoryLabel = computed(() => {
  const map: Record<string, string> = { temp: '临时', test: '测试', followup: '跟进' }
  return draft.value?.category ? map[draft.value.category] || draft.value.category : ''
})

function cardKindLabel(kind: string): string {
  const map: Record<string, string> = {
    issue: '问题',
    requirement: '需求',
    task: '任务',
    standalone: '待办',
    project: '项目',
  }
  return map[kind] || kind
}

function beginEdit(): void {
  const current = draft.value
  if (!current || state.value?.status !== 'pending' || state.value.attempted) return
  editTitle.value = current.title
  editDetails.value = current.details || ''
  editProjectId.value = store.scopeProjectId ?? current.projectId
  editRelatedKey.value = current.related ? `${current.related.kind}:${current.related.id}` : ''
  if (current.kind === 'todo') {
    editCategory.value = current.category || ''
    if (!current.dueDate) {
      editDueMode.value = 'unscheduled'
      editCustomDate.value = ''
    } else if (current.dueDate === todayText.value) {
      editDueMode.value = 'today'
      editCustomDate.value = ''
    } else if (current.dueDate === tomorrowText.value) {
      editDueMode.value = 'tomorrow'
      editCustomDate.value = ''
    } else {
      editDueMode.value = 'custom'
      editCustomDate.value = current.dueDate
    }
  } else {
    editDueMode.value = 'today'
    editCustomDate.value = ''
    editCategory.value = ''
  }
  editError.value = ''
  editing.value = true
}

function cancelEdit(): void {
  editing.value = false
  editError.value = ''
}

function onProjectChange(event: Event): void {
  const raw = (event.target as HTMLSelectElement).value
  editProjectId.value = raw === '' ? null : Number(raw)
  if (editRelatedKey.value) {
    const [kind, id] = editRelatedKey.value.split(':')
    const related = relatedOptions.value.find((card) => card.kind === kind && String(card.id) === id)
    if (related?.projectId != null && related.projectId !== editProjectId.value) {
      editRelatedKey.value = ''
    }
  }
}

function onRelatedChange(event: Event): void {
  editRelatedKey.value = (event.target as HTMLSelectElement).value
  if (!editRelatedKey.value || lockedScope.value) return
  const [kind, id] = editRelatedKey.value.split(':')
  const related = relatedOptions.value.find((card) => card.kind === kind && String(card.id) === id)
  if (related && related.projectId != null) {
    editProjectId.value = related.projectId
    const project = projectStore.getById(String(related.projectId))
    if (!project) editProjectId.value = related.projectId
  }
}

function saveEdit(): void {
  const current = draft.value
  if (!current) return
  const title = editTitle.value.trim()
  if (!title) {
    editError.value = '标题不能为空'
    return
  }
  if (title.length > 128) {
    editError.value = '标题不能超过 128 字符'
    return
  }
  let dueDate = current.dueDate
  if (current.kind === 'todo') {
    if (editDueMode.value === 'today') dueDate = todayText.value
    else if (editDueMode.value === 'tomorrow') dueDate = tomorrowText.value
    else if (editDueMode.value === 'unscheduled') dueDate = null
    else {
      const date = editCustomDate.value
      if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) {
        editError.value = '请选择有效日期'
        return
      }
      const parsed = Date.parse(`${date}T00:00:00Z`)
      if (!Number.isFinite(parsed) || new Date(parsed).toISOString().slice(0, 10) !== date) {
        editError.value = '请选择有效日期'
        return
      }
      dueDate = date
    }
  }
  let related = null
  let relatedProjectId: number | null = null
  if (editRelatedKey.value) {
    const [kind, id] = editRelatedKey.value.split(':')
    const card = relatedOptions.value.find((item) => item.kind === kind && String(item.id) === id)
    if (card) {
      relatedProjectId = card.projectId
      related = {
        kind: card.kind,
        id: card.id,
        title: card.title,
        href: card.href,
      }
    }
  }
  const projectId = lockedScope.value ? store.scopeProjectId : editProjectId.value
  const projectName = projectId === null
    ? null
    : projectStore.getById(String(projectId))?.name || projectOptions.value.find((item) => item.id === projectId)?.name || null
  if (relatedProjectId != null && projectId !== null && relatedProjectId !== projectId) {
    editError.value = '关联记录与所选项目不一致，请重新选择'
    return
  }
  store.updateDraftLocal({
    title,
    details: editDetails.value.trim() || null,
    projectId,
    projectName,
    related,
    dueDate: current.kind === 'todo' ? dueDate : null,
    category: current.kind === 'todo' ? (editCategory.value || null) : null,
  })
  editing.value = false
  editError.value = ''
}

watch(
  () => draft.value?.draftId,
  () => {
    editing.value = false
    editError.value = ''
  },
)
</script>

<template>
  <section v-if="state && draft" class="st-draft" :class="`is-${state.status}`" aria-label="待确认草稿">
    <header class="st-draft-head">
      <div class="st-draft-title">
        <span class="st-draft-mark" aria-hidden="true">
          <FileText v-if="!isTodo" :size="16" />
          <CalendarDays v-else :size="16" />
        </span>
        <div>
          <strong>{{ kindLabel }}</strong>
          <span class="st-draft-status">{{ statusLabel }}</span>
        </div>
      </div>
      <button
        v-if="state.status === 'confirmed' || state.status === 'cancelled'"
        type="button"
        class="st-icon-btn"
        aria-label="关闭草稿卡片"
        title="关闭"
        @click="store.dismissDraft()"
      >
        <X :size="15" />
      </button>
    </header>

    <template v-if="state.status === 'confirmed' && state.result">
      <div class="st-draft-result">
        <CircleCheck :size="18" class="text-[var(--success)]" />
        <p>{{ state.result.message }}</p>
      </div>
      <div class="st-result-links">
        <button
          v-for="link in state.result.links"
          :key="`${link.kind}:${link.id}`"
          type="button"
          class="st-link-btn"
          @click="store.navigate(router, link.href, link)"
        >
          <span>{{ cardKindLabel(link.kind) }}</span>
          <strong>{{ link.title }}</strong>
          <ChevronRight :size="14" />
        </button>
      </div>
      <div v-if="state.result.record.kind === 'issue'" class="st-draft-actions">
        <button
          type="button"
          class="st-btn st-btn-primary"
          @click="store.navigate(router, `/assistant?issue=${state.result!.record.id}`)"
        >
          <Sparkles :size="14" />交给排查助手
        </button>
      </div>
    </template>

    <template v-else-if="state.status === 'cancelled'">
      <p class="st-draft-cancelled">草稿已取消，没有写入任何记录。</p>
    </template>

    <template v-else-if="editing">
      <form class="st-edit-form" @submit.prevent="saveEdit">
        <label>
          <span>标题</span>
          <input
            v-model="editTitle"
            type="text"
            maxlength="128"
            required
            aria-label="草稿标题"
          />
        </label>
        <label>
          <span>补充说明</span>
          <textarea
            v-model="editDetails"
            rows="2"
            maxlength="1000"
            aria-label="草稿补充说明"
            placeholder="可选，将作为问题的症状描述或待办补充"
          />
        </label>
        <div class="st-edit-grid">
          <label>
            <span>归属</span>
            <select
              :value="editProjectId === null ? '' : String(editProjectId)"
              :disabled="lockedScope"
              aria-label="草稿归属"
              @change="onProjectChange"
            >
              <option v-if="!lockedScope" value="">不归属项目（独立）</option>
              <option
                v-for="project in projectOptions"
                :key="project.id"
                :value="String(project.id)"
              >
                {{ project.name }}
              </option>
            </select>
          </label>
          <label v-if="relatedOptions.length">
            <span>关联记录</span>
            <select :value="editRelatedKey" aria-label="草稿关联记录" @change="onRelatedChange">
              <option value="">不关联</option>
              <option
                v-for="card in relatedOptions"
                :key="`${card.kind}:${card.id}`"
                :value="`${card.kind}:${card.id}`"
              >
                {{ cardKindLabel(card.kind) }} · {{ card.title }}
              </option>
            </select>
          </label>
          <template v-if="isTodo">
            <label>
              <span>安排</span>
              <select v-model="editDueMode" aria-label="草稿安排日期类型">
                <option value="today">今天</option>
                <option value="tomorrow">明天</option>
                <option value="unscheduled">未安排（进收件箱）</option>
                <option value="custom">指定日期</option>
              </select>
            </label>
            <label v-if="editDueMode === 'custom'">
              <span>日期</span>
              <input v-model="editCustomDate" type="date" aria-label="草稿指定日期" />
            </label>
            <label>
              <span>分类</span>
              <select v-model="editCategory" aria-label="草稿分类">
                <option value="">无</option>
                <option value="followup">跟进</option>
                <option value="test">测试</option>
                <option value="temp">临时</option>
              </select>
            </label>
          </template>
        </div>
        <p v-if="editError" class="st-inline-error" role="alert">{{ editError }}</p>
        <div class="st-edit-actions">
          <button type="button" class="st-btn" @click="cancelEdit">返回</button>
          <button type="submit" class="st-btn st-btn-primary">更新草稿</button>
        </div>
      </form>
    </template>

    <template v-else>
      <div class="st-draft-body">
        <h4>{{ draft.title }}</h4>
        <p v-if="draft.details" class="st-draft-details">{{ draft.details }}</p>
        <div v-if="draft.related" class="st-draft-related" aria-label="草稿关联目标">
          <div class="st-draft-related-copy">
            <span>确认后将关联到</span>
            <strong>{{ cardKindLabel(draft.related.kind) }}「{{ draft.related.title }}」</strong>
            <small>所属项目：{{ draft.projectName || '未归属项目（独立）' }}</small>
          </div>
          <button
            type="button"
            class="st-draft-related-link"
            :title="`查看原${cardKindLabel(draft.related.kind)}`"
            @click="store.navigate(router, draft.related!.href, {
              ...draft.related!,
              projectId: draft.projectId,
              projectName: draft.projectName,
            })"
          >
            查看原记录
            <ChevronRight :size="13" />
          </button>
        </div>
        <div class="st-draft-meta">
          <span>{{ draft.projectName || '不归属项目（独立）' }}</span>
          <span v-if="isTodo">{{ dueLabel }}</span>
          <span v-if="categoryLabel">{{ categoryLabel }}</span>
        </div>
        <p v-if="state.error" class="st-draft-error" role="alert">
          <AlertTriangle :size="15" />
          <span>{{ state.error }}</span>
        </p>
        <p v-if="state.status === 'failed'" class="st-draft-safety">
          上次提交可能已经写入一部分记录。请先重试完成，系统会复用已创建的记录；不要修改后重复提交。
        </p>
        <div class="st-draft-actions">
          <button
            v-if="state.status === 'pending' && !state.attempted"
            type="button"
            class="st-btn"
            @click="beginEdit"
          >
            <Pencil :size="14" />修改草稿
          </button>
          <button
            type="button"
            class="st-btn st-btn-primary"
            :disabled="state.status === 'confirming'"
            @click="store.confirmDraft()"
          >
            <LoaderCircle v-if="state.status === 'confirming'" :size="14" class="st-spin" />
            <Check v-else :size="14" />
            {{ state.status === 'confirming' ? '正在写入…' : state.status === 'failed' ? '重试提交' : `确认${kindLabel}` }}
          </button>
          <button
            type="button"
            class="st-btn st-btn-quiet"
            :disabled="state.status === 'confirming' || state.attempted"
            :title="state.attempted ? '首次提交可能已写入部分记录，请先重试完成' : '取消草稿，不写入任何记录'"
            @click="store.cancelDraft()"
          >
            取消草稿
          </button>
        </div>
      </div>
    </template>
  </section>
</template>

<style scoped>
.st-draft {
  flex: none;
  max-height: min(44vh, 390px);
  overflow-y: auto;
  margin: 0 14px 9px;
  padding: 13px 14px;
  border: 1px solid var(--border);
  border-radius: 12px;
  background: var(--bg-surface);
  box-shadow: var(--shadow-soft);
  scrollbar-width: thin;
}
.st-draft.is-pending,
.st-draft.is-failed {
  border-color: color-mix(in srgb, var(--warning) 42%, var(--border));
}
.st-draft.is-confirmed {
  border-color: color-mix(in srgb, var(--success) 42%, var(--border));
}
.st-draft-head,
.st-draft-title,
.st-draft-result,
.st-draft-actions,
.st-edit-actions,
.st-result-links {
  display: flex;
  align-items: center;
  gap: 8px;
}
.st-draft-head {
  justify-content: space-between;
  margin-bottom: 9px;
}
.st-draft-title > div {
  display: flex;
  align-items: baseline;
  gap: 8px;
}
.st-draft-title strong {
  color: var(--text-strong);
  font-size: 13px;
}
.st-draft-status {
  color: var(--text-muted);
  font-size: 11px;
}
.st-draft-mark {
  display: grid;
  place-items: center;
  width: 28px;
  height: 28px;
  border-radius: 8px;
  background: var(--accent-soft);
  color: var(--accent);
}
.st-icon-btn {
  display: grid;
  place-items: center;
  width: 28px;
  height: 28px;
  border-radius: 7px;
  color: var(--text-muted);
}
.st-icon-btn:hover {
  background: var(--bg-hover);
  color: var(--text-strong);
}
.st-draft-body h4 {
  margin: 0 0 4px;
  color: var(--text-strong);
  font-size: 14px;
  font-weight: 650;
  line-height: 1.45;
  overflow-wrap: anywhere;
}
.st-draft-related {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin: 8px 0 7px;
  padding: 8px 9px;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: var(--bg-subtle);
}
.st-draft-related-copy {
  display: flex;
  min-width: 0;
  flex-direction: column;
  gap: 2px;
}
.st-draft-related-copy span,
.st-draft-related-copy small {
  color: var(--text-muted);
  font-size: 10px;
}
.st-draft-related-copy strong {
  color: var(--text-strong);
  font-size: 12px;
  line-height: 1.4;
  overflow-wrap: anywhere;
}
.st-draft-related-link {
  display: inline-flex;
  flex: none;
  align-items: center;
  gap: 1px;
  padding: 4px 5px;
  color: var(--accent);
  font-size: 10.5px;
  font-weight: 600;
  white-space: nowrap;
}
.st-draft-related-link:hover {
  text-decoration: underline;
}
.st-draft-details {
  margin: 0 0 7px;
  color: var(--text);
  font-size: 12.5px;
  line-height: 1.55;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
.st-draft-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 5px 10px;
  color: var(--text-muted);
  font-size: 11.5px;
  line-height: 1.5;
}
.st-draft-error {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  margin-top: 9px;
  padding: 8px 9px;
  border-radius: 8px;
  background: color-mix(in srgb, var(--danger) 10%, transparent);
  color: var(--danger);
  font-size: 12px;
  line-height: 1.5;
}
.st-draft-error svg {
  flex: none;
  margin-top: 1px;
}
.st-draft-safety {
  margin-top: 7px;
  color: var(--text-muted);
  font-size: 11.5px;
  line-height: 1.5;
}
.st-draft-actions {
  flex-wrap: wrap;
  margin-top: 11px;
}
.st-draft-cancelled {
  margin: 0;
  color: var(--text-muted);
  font-size: 12.5px;
}
.st-draft-result {
  align-items: flex-start;
  color: var(--text-strong);
  font-size: 13px;
  line-height: 1.5;
}
.st-draft-result svg {
  flex: none;
  margin-top: 1px;
}
.st-result-links {
  flex-wrap: wrap;
  margin-top: 9px;
}
.st-link-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  max-width: 100%;
  min-height: 32px;
  padding: 5px 8px;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: var(--bg-subtle);
  color: var(--text);
  font-size: 12px;
}
.st-link-btn > span {
  color: var(--text-muted);
  font-size: 10.5px;
}
.st-link-btn strong {
  max-width: 220px;
  overflow: hidden;
  color: var(--text-strong);
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.st-link-btn:hover {
  border-color: var(--border-strong);
  color: var(--accent);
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
.st-btn-quiet {
  border-color: transparent;
  background: transparent;
  color: var(--text-muted);
}
.st-edit-form {
  display: grid;
  gap: 9px;
}
.st-edit-form label {
  display: grid;
  gap: 4px;
  min-width: 0;
  color: var(--text-muted);
  font-size: 11px;
}
.st-edit-form input,
.st-edit-form textarea,
.st-edit-form select {
  width: 100%;
  min-width: 0;
  padding: 7px 8px;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: var(--bg-surface);
  color: var(--text-strong);
  font: inherit;
  font-size: 12.5px;
}
.st-edit-form textarea {
  resize: vertical;
  line-height: 1.5;
}
.st-edit-form input:focus,
.st-edit-form textarea:focus,
.st-edit-form select:focus {
  outline: 2px solid color-mix(in srgb, var(--accent) 55%, transparent);
  outline-offset: 1px;
  border-color: var(--accent);
}
.st-edit-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}
.st-inline-error {
  margin: 0;
  color: var(--danger);
  font-size: 11.5px;
}
.st-edit-actions {
  justify-content: flex-end;
}
.st-spin {
  animation: st-spin 0.8s linear infinite;
}
@keyframes st-spin {
  to {
    transform: rotate(360deg);
  }
}
@media (max-width: 520px) {
  .st-draft {
    margin-inline: 10px;
    max-height: 40vh;
  }
  .st-edit-grid {
    grid-template-columns: 1fr;
  }
}
</style>
