<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { format } from 'date-fns'
import {
  ArrowLeft,
  Check,
  Expand,
  ListChecks,
  Plus,
  RefreshCw,
  Repeat,
  Shrink,
  Trash2,
} from 'lucide-vue-next'
import type { Field, FieldValue } from '@/shared/types'
import { useTaskStore } from '@/entities/task/store'
import { useFieldStore } from '@/entities/field/store'
import { useToastStore } from '@/shared/ui/toast-store'
import { taskApi } from '@/entities/task/api'
import MarkdownEditor from './MarkdownEditor.vue'
import FieldChip from './FieldChip.vue'
import Dialog from '@/shared/ui/Dialog.vue'
import Button from '@/shared/ui/Button.vue'
import Dropdown from '@/shared/ui/Dropdown.vue'
import { findOption } from '@/shared/lib/values'
import { fieldLabel } from '@/entities/field/labels'

const route = useRoute()
const router = useRouter()
const taskStore = useTaskStore()
const fieldStore = useFieldStore()
const toastStore = useToastStore()

const projectId = computed(() => String(route.params.projectId))
const taskId = computed(() => String(route.params.taskId))
const sourceBack = computed(() => {
  const from = route.query.from
  if (typeof from !== 'string' || !from.startsWith('/') || from.startsWith('//')) return null
  if (from.startsWith('/issues/')) return { path: from, label: '返回问题' }
  if (from.startsWith('/requirements')) return { path: from, label: '返回需求' }
  if (from.startsWith('/learning')) return { path: from, label: '返回学习' }
  return { path: from, label: '返回来源' }
})

const task = computed(() => taskStore.getTask(taskId.value) ?? null)
const fields = computed<Field[]>(() =>
  fieldStore
    .fields(projectId.value)
    .filter((f) => !(f.isBuiltin && f.name === 'title'))
    .sort((a, b) => a.sort - b.sort),
)

const markdown = ref('')
const version = ref(0)
const ready = ref(false)
const loadFailed = ref(false)

type SaveStatus = 'idle' | 'saving' | 'saved' | 'error' | 'conflict'
const status = ref<SaveStatus>('idle')
const savedAt = ref('')
const dirty = ref(false)
const conflictOpen = ref(false)
const immersive = ref(false)

let saveTimer: number | null = null
const DEBOUNCE = 800

async function init() {
  ready.value = false
  loadFailed.value = false
  try {
    if (!taskStore.getTask(taskId.value)) await taskStore.loadFor(projectId.value)
    if (!fieldStore.fields(projectId.value).length) await fieldStore.loadFor(projectId.value)
    if (task.value) {
      const content = await taskApi.getContent(taskId.value)
      markdown.value = content.markdown
      version.value = content.version
    }
  } catch {
    loadFailed.value = true
  }
  ready.value = true
}

onMounted(async () => {
  await init()
  window.addEventListener('beforeunload', onBeforeUnload)
})
onBeforeUnmount(() => {
  window.removeEventListener('beforeunload', onBeforeUnload)
  if (saveTimer) window.clearTimeout(saveTimer)
})

function onBeforeUnload(e: BeforeUnloadEvent) {
  if (dirty.value || status.value === 'saving') {
    e.preventDefault()
    e.returnValue = ''
  }
}

/* ---------- title ---------- */
const titleRef = ref<HTMLElement | null>(null)

function onTitleBlur() {
  const el = titleRef.value
  if (!el) return
  const next = el.textContent?.trim() ?? ''
  if (!next) {
    el.textContent = task.value?.title ?? ''
    return
  }
  if (task.value && next !== task.value.title) {
    void taskStore.rename(taskId.value, next).catch(() => toastStore.error('标题保存失败'))
  }
}

/* ---------- markdown autosave ---------- */
function onMarkdownChange(next: string) {
  markdown.value = next
  dirty.value = true
  status.value = 'saving'
  if (saveTimer) window.clearTimeout(saveTimer)
  saveTimer = window.setTimeout(() => {
    void save()
  }, DEBOUNCE)
}

async function save() {
  if (!ready.value || loadFailed.value || !task.value) return
  status.value = 'saving'
  try {
    const content = await taskApi.saveContent(taskId.value, markdown.value, version.value)
    version.value = content.version
    markdown.value = content.markdown
    dirty.value = false
    status.value = 'saved'
    savedAt.value = format(new Date(), 'HH:mm:ss')
  } catch (err) {
    const axiosErr = err as { response?: { status?: number } }
    if (axiosErr.response?.status === 409) {
      status.value = 'conflict'
      conflictOpen.value = true
    } else {
      status.value = 'error'
    }
  }
}

async function reloadServer() {
  const content = await taskApi.getContent(taskId.value)
  markdown.value = content.markdown
  version.value = content.version
  conflictOpen.value = false
  dirty.value = false
  status.value = 'saved'
}

/* ---------- field chips ---------- */
async function setField(field: Field, value: FieldValue) {
  try {
    await taskStore.setFieldValue(taskId.value, field.id, value)
  } catch {
    toastStore.error('字段保存失败，已回滚')
  }
}

function chipSummary(field: Field): string {
  const v = task.value?.values[field.id]
  if (v === null || v === undefined || v === '') return ''
  if (field.type === 'select') {
    return findOption(field, String(v))?.name ?? String(v)
  }
  if (Array.isArray(v)) {
    return v.map((id) => findOption(field, id)?.name ?? id).join(', ')
  }
  if (field.type === 'date') {
    const d = new Date(String(v))
    return Number.isNaN(d.getTime()) ? String(v) : format(d, 'yyyy/MM/dd')
  }
  return String(v)
}

/* ---------- subtasks ---------- */
const statusField = computed<Field | undefined>(() =>
  fieldStore
    .fields(projectId.value)
    .find((f) => f.isBuiltin && f.name === 'status'),
)
const todoOptionId = computed(
  () => statusField.value?.options.find((o) => o.role === 'todo')?.id,
)
const doneOptionId = computed(
  () => statusField.value?.options.find((o) => o.role === 'done')?.id,
)

/** 直接子任务，按 sort 升序 */
const subtasks = computed(() =>
  taskStore
    .tasks(projectId.value)
    .filter((t) => t.parentId === taskId.value)
    .sort((a, b) => a.sort - b.sort),
)

function isSubtaskDone(sub: { values: Record<string, unknown> }): boolean {
  return (
    !!statusField.value &&
    !!doneOptionId.value &&
    sub.values[statusField.value.id] === doneOptionId.value
  )
}

async function toggleSubtask(sub: { id: string; values: Record<string, unknown> }) {
  if (!statusField.value || !todoOptionId.value || !doneOptionId.value) return
  const next = isSubtaskDone(sub) ? todoOptionId.value : doneOptionId.value
  try {
    await taskStore.setFieldValue(sub.id, statusField.value.id, next)
  } catch {
    toastStore.error('状态更新失败')
  }
}

const newSubtaskTitle = ref('')
async function addSubtask() {
  const title = newSubtaskTitle.value.trim()
  if (!title) return
  await taskStore.create(projectId.value, { title, parentId: taskId.value })
  newSubtaskTitle.value = ''
}

function openSubtask(id: string) {
  router.push(`/p/${projectId.value}/task/${id}`)
}

/* ---------- repeat rule ---------- */
const REPEAT_LABELS: Record<string, string> = { daily: '每天', weekly: '每周', monthly: '每月' }
const repeatOptions: { key: string; rule: 'daily' | 'weekly' | 'monthly' | null; label: string }[] = [
  { key: 'daily', rule: 'daily', label: '每天' },
  { key: 'weekly', rule: 'weekly', label: '每周' },
  { key: 'monthly', rule: 'monthly', label: '每月' },
  { key: 'none', rule: null, label: '不重复' },
]
const repeatOpen = ref(false)
const currentRepeatRule = computed(() => task.value?.repeatRule ?? null)
const repeatLabel = computed(() => {
  const rule = currentRepeatRule.value
  return rule && REPEAT_LABELS[rule] ? `${REPEAT_LABELS[rule]}重复` : '重复'
})

async function onRepeatSelect(key: string) {
  repeatOpen.value = false
  const opt = repeatOptions.find((o) => o.key === key)
  if (!opt || !task.value || opt.rule === currentRepeatRule.value) return
  try {
    await taskApi.setRepeatRule(taskId.value, opt.rule)
    if (task.value) task.value.repeatRule = opt.rule
    toastStore.success(opt.rule ? `已设为${REPEAT_LABELS[opt.rule]}重复` : '已清除重复')
  } catch {
    toastStore.error('重复规则保存失败')
  }
}

/* ---------- delete ---------- */
const deleteOpen = ref(false)
const deleting = ref(false)

async function confirmDelete() {
  if (deleting.value) return
  deleting.value = true
  try {
    await taskStore.remove(taskId.value)
    deleteOpen.value = false
    toastStore.success('任务已删除')
    await router.push(`/p/${projectId.value}`)
  } catch {
    toastStore.error('删除失败')
  } finally {
    deleting.value = false
  }
}

/* ---------- close / keys ---------- */
function close() {
  if (route.name !== 'task-detail') return
  if (sourceBack.value) {
    void router.push(sourceBack.value.path)
    return
  }
  router.back()
}

function onKeydown(e: KeyboardEvent) {
  if ((e.metaKey || e.ctrlKey) && e.key === 'e') {
    e.preventDefault()
    titleRef.value?.focus()
    return
  }
  if ((e.metaKey || e.ctrlKey) && e.key === 's') {
    e.preventDefault()
    if (saveTimer) window.clearTimeout(saveTimer)
    void save()
    return
  }
  if (e.key === 'Escape') {
    if (immersive.value) {
      immersive.value = false
    } else if (status.value !== 'conflict') {
      close()
    }
  }
}

const statusText = computed(() => {
  switch (status.value) {
    case 'saving':
      return '保存中…'
    case 'saved':
      return `已保存 ${savedAt.value}`
    case 'error':
      return '保存失败'
    case 'conflict':
      return '内容冲突'
    default:
      return ''
  }
})
</script>

<template>
  <!-- 半透明遮罩（沉浸模式时不显示） -->
  <div
    v-if="!immersive"
    class="fixed inset-0 z-[110] bg-slate-950/40 anim-fade"
    @click="close"
  />
  <div
    class="fixed right-0 top-0 z-[120] h-full overflow-y-auto shadow-[var(--shadow-pop)] anim-drawer border-l border-[var(--border)] bg-[var(--bg-surface)] w-full md:w-[min(740px,78vw)]"
    :class="immersive ? 'noise-bg' : ''"
    :style="immersive ? { width: '100%' } : undefined"
    @keydown="onKeydown"
    tabindex="-1"
  >
    <!-- top chrome -->
    <div
      v-if="!immersive"
      class="sticky top-0 z-20 flex h-14 items-center gap-2 border-b border-[var(--border)] bg-[var(--bg-surface)]/85 px-3 backdrop-blur-md"
    >
      <button
        class="flex h-8 w-8 items-center justify-center rounded-[8px] text-[var(--text-muted)] hover:bg-[var(--bg-hover)] hover:text-[var(--text)]"
        aria-label="返回" @click="close"
      >
        <ArrowLeft :size="17" />
      </button>
      <span class="text-[13px] text-[var(--text-muted)]">
        {{ sourceBack?.label || (task?.projectId ? '任务详情 · #' + taskId : '') }}
      </span>
      <span class="flex-1" />
      <span
        class="flex items-center gap-1.5 text-[12px]"
        :class="{
          'text-[var(--text-muted)]': status === 'saving' || status === 'idle' || status === 'saved',
          'text-[var(--danger)]': status === 'error' || status === 'conflict',
        }"
      >
        <span
          v-if="status === 'saving'"
          class="h-3 w-3 rounded-full border-[1.5px] border-current border-t-transparent animate-spin"
        />
        <Check v-else-if="status === 'saved'" :size="13" class="text-[var(--success)]" />
        <RefreshCw v-else-if="status === 'error'" :size="12" class="cursor-pointer" @click="save" />
        {{ statusText }}
        <button
          v-if="status === 'error'"
          class="ml-1 text-[var(--text-strong)] underline underline-offset-2 hover:text-[var(--text)]"
          @click="save"
        >
          重试
        </button>
      </span>
      <button
        class="flex h-8 w-8 items-center justify-center rounded-[8px] text-[var(--text-muted)] hover:bg-[var(--bg-hover)] hover:text-[var(--danger)]"
        aria-label="删除任务" :disabled="!task" @click="deleteOpen = true"
      >
        <Trash2 :size="16" />
      </button>
      <button
        class="flex h-8 w-8 items-center justify-center rounded-[8px] text-[var(--text-muted)] hover:bg-[var(--bg-hover)] hover:text-[var(--text)]"
        aria-label="进入沉浸模式" :disabled="!ready || !task || loadFailed" @click="immersive = true"
      >
        <Expand :size="16" />
      </button>
    </div>

    <!-- immersive exit -->
    <button
      v-if="immersive"
      class="fixed right-4 top-4 z-30 flex h-9 w-9 items-center justify-center rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)] text-[var(--text-muted)] opacity-70 transition-opacity hover:opacity-100 hover:text-[var(--text)] focus:opacity-100"
      aria-label="退出沉浸模式" @click="immersive = false"
    >
      <Shrink :size="16" />
    </button>

    <div v-if="loadFailed" class="m-6 rounded-xl bg-app p-6" role="alert">
      任务内容加载失败，请重试。<Button class="ml-3" @click="init">重试</Button>
    </div>
    <div v-else-if="ready && task" class="mx-auto px-6 py-10 pb-24" style="max-width:720px">
      <h1
        ref="titleRef"
        contenteditable="true"
        spellcheck="false"
        class="mb-6 text-[24px] font-bold leading-[1.25] tracking-tight outline-none break-words empty:before:content-['未命名任务'] empty:before:text-[var(--text-faint)]"
        @blur="onTitleBlur"
      >{{ task.title }}</h1>

      <!-- field chips -->
      <div v-if="!immersive" class="mb-7 grid grid-cols-[82px_minmax(0,1fr)] gap-x-3 gap-y-1.5 rounded-xl border border-line bg-app p-4">
        <template v-for="field in fields" :key="field.id">
          <span class="pt-1.5 text-[12px] text-[var(--text-muted)]">{{ fieldLabel(field) }}</span>
          <FieldChip :field="field" :summary="chipSummary(field)" :value="task.values[field.id]" @set="(v) => setField(field, v)" />
        </template>

        <!-- repeat rule -->
        <span class="pt-1.5 text-[12px] text-[var(--text-muted)]">重复</span>
        <Dropdown :open="repeatOpen" placement="bottom-start" :width="160" @close="repeatOpen = false">
          <template #trigger>
            <button
              class="flex h-8 w-fit items-center gap-1.5 rounded-[8px] px-2 text-[13px] transition-colors hover:bg-[var(--bg-hover)]"
              @click.stop="repeatOpen = !repeatOpen"
            >
              <Repeat
                :size="13"
                :class="currentRepeatRule ? 'text-[var(--text-strong)]' : 'text-[var(--text-faint)]'"
              />
              <span :class="currentRepeatRule ? 'text-[var(--text-strong)]' : 'text-[var(--text-muted)]'">{{ repeatLabel }}</span>
            </button>
          </template>
          <div>
            <button
              v-for="opt in repeatOptions"
              :key="opt.key"
              class="flex w-full items-center rounded-[8px] px-2.5 h-8 text-[13px] hover:bg-[var(--bg-hover)]"
              :class="currentRepeatRule === opt.rule ? 'font-medium text-[var(--text-strong)]' : ''"
              @click="onRepeatSelect(opt.key)"
            >
              {{ opt.label }}
            </button>
          </div>
        </Dropdown>
      </div>

      <!-- subtasks -->
      <div class="mb-7 border-b border-line pb-5">
        <div class="mb-2 flex items-center gap-2 text-[12px]">
          <ListChecks :size="14" class="text-[var(--text-muted)]" />
          <span class="text-[var(--text-muted)]">子任务</span>
          <template v-if="subtasks.length">
            <span class="tnum font-medium text-[var(--text-strong)]">
              {{ subtasks.filter((s) => isSubtaskDone(s)).length }}/{{ subtasks.length }}
            </span>
          </template>
        </div>
        <ul v-if="subtasks.length" class="space-y-0.5">
          <li
            v-for="sub in subtasks"
            :key="sub.id"
            class="group flex items-center gap-2 rounded-[8px] px-1.5 py-1 text-[13px] hover:bg-[var(--bg-hover)]"
          >
            <button
              class="flex h-[18px] w-[18px] shrink-0 items-center justify-center rounded-[5px] border transition-colors"
              :class="isSubtaskDone(sub)
                ? 'border-[var(--success)] bg-[var(--success)] text-white'
                : 'border-[var(--border-strong)] text-transparent hover:border-[var(--text-muted)]'"
              @click="toggleSubtask(sub)"
            >
              <Check :size="12" />
            </button>
            <button
              class="min-w-0 flex-1 truncate text-left"
              :class="isSubtaskDone(sub)
                ? 'text-[var(--text-faint)] line-through'
                : 'text-[var(--text-strong)]'"
              @click="openSubtask(sub.id)"
            >
              {{ sub.title }}
            </button>
          </li>
        </ul>
        <div class="flex items-center gap-2">
          <input
            v-model="newSubtaskTitle"
            class="h-8 flex-1 rounded-[8px] border border-[var(--control-border)] bg-[var(--bg-surface)] px-3 text-[13px] outline-none transition-all placeholder:text-[var(--text-faint)] focus:border-[var(--accent)] focus:ring-2 focus:ring-[var(--accent)]/20"
            placeholder="添加子任务，回车确认"
            @keydown.enter="addSubtask"
          />
          <button
            class="flex h-8 w-8 shrink-0 items-center justify-center rounded-[8px] text-[var(--text-muted)] transition-colors hover:bg-[var(--bg-hover)] hover:text-[var(--text)]"
            @click="addSubtask"
          >
            <Plus :size="15" />
          </button>
        </div>
      </div>

      <!-- body -->
      <MarkdownEditor :markdown="markdown" @change="onMarkdownChange" />
    </div>

    <div v-else-if="ready" class="flex h-full items-center justify-center text-[var(--text-muted)] text-[13px]">
      任务不存在或已被删除。
    </div>
    <div v-else class="animate-pulse space-y-5 p-8" role="status" aria-label="加载任务">
      <div class="h-8 w-1/2 rounded-lg bg-subtle" /><div class="h-48 rounded-xl bg-subtle" />
    </div>
  </div>

  <!-- delete confirm dialog -->
  <Dialog :open="deleteOpen" title="删除任务" :width="440" @close="deleteOpen = false">
    <p class="mb-1 text-[14px] font-medium text-[var(--text-strong)] break-words">
      {{ task?.title }}
    </p>
    <p class="text-[13px] text-[var(--danger)] leading-relaxed">
      此任务及其所有子任务将被永久删除，此操作不可撤销。
    </p>
    <template #footer>
      <Button @click="deleteOpen = false">取消</Button>
      <Button variant="danger" :disabled="deleting" @click="confirmDelete">
        {{ deleting ? '删除中…' : '确认删除' }}
      </Button>
    </template>
  </Dialog>

  <!-- 409 conflict dialog -->
  <Dialog :open="conflictOpen" title="内容冲突" :width="440" @close="conflictOpen = false">
    <p class="text-[13px] text-[var(--text-muted)] leading-relaxed">
      该任务的内容在别处被修改过（版本不一致）。为避免覆盖，你可以选择保留本地编辑，或加载服务器上的最新版本。
    </p>
    <template #footer>
      <Button variant="primary" @click="conflictOpen = false">保留本地</Button>
      <Button @click="reloadServer">加载服务器版本</Button>
    </template>
  </Dialog>
</template>
