<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { format } from 'date-fns'
import {
  ArrowLeft,
  Check,
  Expand,
  RefreshCw,
  Shrink,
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
import { findOption } from '@/shared/lib/values'

const route = useRoute()
const router = useRouter()
const taskStore = useTaskStore()
const fieldStore = useFieldStore()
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
    class="fixed right-0 top-0 z-[120] h-full overflow-y-auto shadow-[var(--shadow-pop)] anim-drawer border-l border-[var(--border)] bg-[var(--bg-app)] w-full md:w-[56%] lg:w-[50%] xl:w-[46%]"
    :class="immersive ? 'noise-bg' : ''"
    :style="immersive ? { width: '100%' } : undefined"
    @keydown="onKeydown"
    tabindex="-1"
  >
    <!-- top chrome -->
    <div
      v-if="!immersive"
      class="sticky top-0 z-20 flex h-12 items-center gap-2 border-b border-[var(--border)] bg-[var(--bg-app)]/85 px-3 backdrop-blur-md"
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
        class="flex items-center gap-1.5 text-[12.5px]"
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
          class="ml-1 font-medium text-[var(--accent)] hover:underline"
          @click="save"
        >
          重试
        </button>
      </span>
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
      class="fixed right-4 top-4 z-30 flex h-9 w-9 items-center justify-center rounded-[10px] border border-[var(--border)] bg-[var(--bg-surface)] text-[var(--text-muted)] opacity-0 transition-opacity hover:text-[var(--text)] focus:opacity-100"
      @click="immersive = false"
    >
      <Shrink :size="16" />
    </button>

    <div v-if="ready && task" class="mx-auto px-6 py-10 pb-24" style="max-width:720px">
      <h1
        ref="titleRef"
        contenteditable="true"
        spellcheck="false"
        class="mb-5 text-[34px] leading-[1.18] outline-none break-words empty:before:content-['未命名任务'] empty:before:text-[var(--text-faint)]"
        @blur="onTitleBlur"
      >{{ task.title }}</h1>

      <!-- field chips -->
      <div v-if="!immersive" class="mb-10 grid grid-cols-[92px_1fr] gap-x-3 gap-y-1.5">
        <template v-for="field in fields" :key="field.id">
          <span class="pt-1.5 text-[12.5px] text-[var(--text-muted)]">{{ field.name }}</span>
          <FieldChip :field="field" :summary="chipSummary(field)" :value="task.values[field.id]" @set="(v) => setField(field, v)" />
        </template>
      </div>

      <!-- body -->
      <MarkdownEditor :markdown="markdown" @change="onMarkdownChange" />
    </div>

    <div v-else-if="ready" class="flex h-full items-center justify-center text-[var(--text-muted)] text-[13px]">
      任务不存在或已被删除。
    </div>
  </div>

  <!-- 409 conflict dialog -->
  <Dialog :open="conflictOpen" title="内容冲突" :width="440" @close="conflictOpen = false">
    <p class="text-[13.5px] text-[var(--text-muted)] leading-relaxed">
      该任务的内容在别处被修改过（版本不一致）。为避免覆盖，你可以选择保留本地编辑，或加载服务器上的最新版本。
    </p>
    <template #footer>
      <Button variant="primary" @click="conflictOpen = false">保留本地</Button>
      <Button @click="reloadServer">加载服务器版本</Button>
    </template>
  </Dialog>
</template>
