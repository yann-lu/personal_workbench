<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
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
  Timer,
  Trash2,
} from 'lucide-vue-next'
import type { Field, FieldValue } from '@/shared/types'
import { useTaskStore } from '@/entities/task/store'
import { useFieldStore } from '@/entities/field/store'
import { usePomodoroStore } from '@/stores/pomodoro'
import { useToastStore } from '@/shared/ui/toast-store'
import { taskApi } from '@/entities/task/api'
import { pomodoroApi } from '@/entities/pomodoro/api'
import type { TaskFocus } from '@/entities/pomodoro/types'
import MarkdownEditor from './MarkdownEditor.vue'
import FieldChip from './FieldChip.vue'
import Dialog from '@/shared/ui/Dialog.vue'
import Button from '@/shared/ui/Button.vue'
import Dropdown from '@/shared/ui/Dropdown.vue'
import Tooltip from '@/shared/ui/Tooltip.vue'
import { useStartFocus } from '@/shared/lib/useStartFocus'
import { findOption } from '@/shared/lib/values'
import { fieldLabel } from '@/entities/field/labels'

const route = useRoute()
const router = useRouter()
const taskStore = useTaskStore()
const fieldStore = useFieldStore()
const pomodoroStore = usePomodoroStore()
const toastStore = useToastStore()

const projectId = computed(() => String(route.params.projectId))
const taskId = computed(() => String(route.params.taskId))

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
  if (!taskStore.getTask(taskId.value)) {
    await taskStore.loadFor(projectId.value)
  }
  if (fieldStore.fields(projectId.value).length === 0) {
    await fieldStore.loadFor(projectId.value)
  }
  try {
    const content = await taskApi.getContent(taskId.value)
    markdown.value = content.markdown
    version.value = content.version
  } catch {
    markdown.value = ''
    version.value = 0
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

/* ---------- start focus ---------- */
const { startFocusFor } = useStartFocus()
function startFocus() {
  void startFocusFor(taskId.value)
}

/* ---------- focus records ---------- */
const taskFocus = ref<TaskFocus | null>(null)

async function loadTaskFocus() {
  taskFocus.value = null
  try {
    taskFocus.value = await pomodoroApi.fetchTaskFocus(taskId.value)
  } catch {
    taskFocus.value = null
  }
}

watch(taskId, () => {
  void loadTaskFocus()
}, { immediate: true })

const recentSessions = computed(() => {
  const sessions = taskFocus.value?.sessions ?? []
  return [...sessions]
    .sort((a, b) => Date.parse(b.startedAt) - Date.parse(a.startedAt))
    .slice(0, 5)
})

/** 与 WorkbenchHome 的 formatDuration 同风格："X 小时 Y 分钟" */
function formatDuration(totalSeconds: number): string {
  const s = Math.max(0, Math.floor(totalSeconds))
  if (s <= 0) return '0 分钟'
  if (s < 60) return `${s} 秒`
  const minutes = Math.floor(s / 60)
  if (minutes < 60) return `${minutes} 分钟`
  const hours = Math.floor(minutes / 60)
  const rest = minutes % 60
  return rest === 0 ? `${hours} 小时` : `${hours} 小时 ${rest} 分钟`
}

/** 紧凑时长："2h 35m" / "35m" / "<1m" */
function compactDuration(totalSeconds: number): string {
  const totalMinutes = Math.floor(Math.max(0, totalSeconds) / 60)
  if (totalMinutes < 1) return '<1m'
  const hours = Math.floor(totalMinutes / 60)
  const restMinutes = totalMinutes % 60
  if (hours === 0) return `${restMinutes}m`
  return restMinutes === 0 ? `${hours}h` : `${hours}h ${restMinutes}m`
}

function formatSessionStart(startedAt: string): string {
  const d = new Date(startedAt)
  return Number.isNaN(d.getTime()) ? startedAt : format(d, 'MM-dd HH:mm')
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
    class="fixed inset-0 z-[110] bg-black/20 backdrop-blur-[1px] anim-fade"
    @click="close"
  />
  <div
    class="fixed right-0 top-0 z-[120] h-full overflow-y-auto shadow-[var(--shadow-pop)] anim-drawer border-l border-[var(--border)] bg-[var(--bg-surface)] w-full md:w-[56%] lg:w-[50%] xl:w-[46%]"
    :class="immersive ? 'noise-bg' : ''"
    :style="immersive ? { width: '100%' } : undefined"
    @keydown="onKeydown"
    tabindex="-1"
  >
    <!-- top chrome -->
    <div
      v-if="!immersive"
      class="sticky top-0 z-20 flex h-12 items-center gap-2 border-b border-[var(--border)] bg-[var(--bg-surface)]/85 px-3 backdrop-blur-md"
    >
      <button
        class="flex h-8 w-8 items-center justify-center rounded-[8px] text-[var(--text-muted)] hover:bg-[var(--bg-hover)] hover:text-[var(--text)]"
        @click="close"
      >
        <ArrowLeft :size="17" />
      </button>
      <span class="text-[13px] text-[var(--text-muted)]">{{ task?.projectId ? '任务' : '' }}</span>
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
      <Tooltip :text="pomodoroStore.phase === 'idle' ? '开始专注' : '查看专注'">
        <button
          class="flex h-8 w-8 items-center justify-center rounded-[8px] text-[var(--text-muted)] hover:bg-[var(--bg-hover)] hover:text-[var(--text)]"
          @click="startFocus"
        >
          <Timer :size="16" />
        </button>
      </Tooltip>
      <button
        class="flex h-8 w-8 items-center justify-center rounded-[8px] text-[var(--text-muted)] hover:bg-[var(--bg-hover)] hover:text-[var(--danger)]"
        @click="deleteOpen = true"
      >
        <Trash2 :size="16" />
      </button>
      <button
        class="flex h-8 w-8 items-center justify-center rounded-[8px] text-[var(--text-muted)] hover:bg-[var(--bg-hover)] hover:text-[var(--text)]"
        @click="immersive = true"
      >
        <Expand :size="16" />
      </button>
    </div>

    <!-- immersive exit -->
    <button
      v-if="immersive"
      class="fixed right-4 top-4 z-30 flex h-9 w-9 items-center justify-center rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)] text-[var(--text-muted)] opacity-0 transition-opacity hover:text-[var(--text)] focus:opacity-100"
      @click="immersive = false"
    >
      <Shrink :size="16" />
    </button>

    <div v-if="ready && task" class="mx-auto px-6 py-10 pb-24" style="max-width:720px">
      <h1
        ref="titleRef"
        contenteditable="true"
        spellcheck="false"
        class="mb-6 text-[24px] font-bold leading-[1.25] tracking-tight outline-none break-words empty:before:content-['未命名任务'] empty:before:text-[var(--text-faint)]"
        @blur="onTitleBlur"
      >{{ task.title }}</h1>

      <!-- field chips -->
      <div v-if="!immersive" class="mb-10 grid grid-cols-[84px_1fr] gap-x-3 gap-y-1.5">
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
      <div class="mb-10">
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

      <!-- focus records -->
      <div v-if="!immersive && taskFocus" class="mb-10">
        <div class="mb-2 flex items-baseline gap-2 text-[12px]">
          <span class="text-[var(--text-muted)]">专注记录</span>
          <template v-if="taskFocus.count > 0">
            <span class="tnum font-medium text-[var(--text-strong)]">{{ formatDuration(taskFocus.totalSeconds) }}</span>
            <span class="tnum text-[var(--text-faint)]">· 共 {{ taskFocus.count }} 次</span>
          </template>
        </div>
        <p v-if="taskFocus.count === 0" class="text-[12px] text-[var(--text-faint)]">还没有专注记录</p>
        <div v-else class="space-y-px">
          <div
            v-for="session in recentSessions"
            :key="session.id"
            class="flex items-center gap-3 rounded-[8px] px-2 py-1.5 text-[12px] hover:bg-[var(--bg-hover)]"
          >
            <span class="tnum text-[var(--text-muted)]">{{ formatSessionStart(session.startedAt) }}</span>
            <span class="tnum text-[var(--text)]">{{ compactDuration(session.elapsedSeconds) }}</span>
            <span class="text-[var(--text-faint)]">{{ session.mode === 1 ? '正计时' : session.mode === 3 ? '补录' : '倒计时' }}</span>
          </div>
        </div>
      </div>

      <!-- body -->
      <MarkdownEditor :markdown="markdown" @change="onMarkdownChange" />
    </div>

    <div v-else-if="ready" class="flex h-full items-center justify-center text-[var(--text-muted)] text-[13px]">
      任务不存在或已被删除。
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
