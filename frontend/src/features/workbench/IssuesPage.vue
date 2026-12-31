<script setup lang="ts">
import EmptyState from '@/shared/ui/EmptyState.vue'
import Skeleton from '@/shared/ui/Skeleton.vue'
import { Plus, SlidersHorizontal, RotateCcw, Sparkles } from 'lucide-vue-next'
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { workbenchApi, type Issue, type IssueInput, type IssueTimelineEntry } from '@/entities/workbench/api'
import { useProjectStore } from '@/entities/project/store'
import { taskApi } from '@/entities/task/api'
import { getDesktopBridge, type LocalHit } from '@/shared/lib/desktop'

import Tag from '@/shared/ui/Tag.vue'

const statuses = {
  investigating: { label: '排查中', color: 'orange' },
  resolved: { label: '已解决', color: 'green' },
  review: { label: '待跟进', color: 'green' },
} as const

function displayDate(value: string) {
  return value.replace('T', ' ').slice(0, 16)
}

const PAGE_SIZE = 20

const route = useRoute()
const router = useRouter()
const bridge = getDesktopBridge()
const projectStore = useProjectStore()
const rows = ref<Issue[]>([])
const total = ref(0)
const page = ref(1)
const loading = ref(false)
const error = ref('')
const saving = ref(false)
const systemName = ref('')
const status = ref('')
const from = ref('')
const to = ref('')
type ViewMode = 'list' | 'create' | 'edit'
const viewMode = ref<ViewMode>('list')
const viewport = ref<HTMLElement>()
watch(viewMode, () => viewport.value?.scrollTo({ top: 0 }))

const editingId = ref<number | null>(null)
const localQuery = ref('')
const localHits = ref<LocalHit[]>([])
interface TaskOption {
  id: number
  title: string
  projectId: number
  projectName: string
}
const taskOptions = ref<TaskOption[]>([])
const taskOptionsLoading = ref(false)
const taskOptionsLoaded = ref(false)
const taskSearch = ref('')

const empty = (): IssueInput => ({
  title: '',
  occurredAt: null,
  systemName: '',
  environment: '',
  symptom: '',
  impact: '',
  steps: '',
  rootCause: '',
  resolution: '',
  reviewAction: '',
  status: 'investigating',
  taskId: Number(route.query.taskId) || null,
  localRef: null,
})
const draft = ref<IssueInput>(empty())
const timeline = ref<IssueTimelineEntry[]>([])

const totalPages = computed(() => Math.max(1, Math.ceil(total.value / PAGE_SIZE)))
const pageLabel = computed(() => `第 ${page.value} / ${totalPages.value} 页，共 ${total.value} 条`)
const showingForm = computed(() => viewMode.value === 'create' || viewMode.value === 'edit')
const formTitle = computed(() => (viewMode.value === 'edit' ? '编辑问题' : '记录问题'))
const listInFlight = ref(false)
const filteredTaskOptions = computed(() => {
  const term = taskSearch.value.trim().toLowerCase()
  if (!term) return taskOptions.value.slice(0, 60)
  return taskOptions.value
    .filter((item) => `${item.title} ${item.projectName}`.toLowerCase().includes(term))
    .slice(0, 60)
})
const selectedTask = computed(() => taskOptions.value.find((item) => item.id === draft.value.taskId))

function listParams() {
  return {
    systemName: systemName.value || undefined,
    status: status.value || undefined,
    from: from.value || undefined,
    to: to.value || undefined,
    taskId: route.query.taskId || undefined,
    page: page.value,
    size: PAGE_SIZE,
  }
}

async function load() {
  if (listInFlight.value) return
  listInFlight.value = true
  loading.value = true
  error.value = ''
  try {
    const data = await workbenchApi.issuesPage(listParams())
    rows.value = data.records
    total.value = data.total
    if (page.value > totalPages.value) {
      page.value = totalPages.value
      if (page.value !== data.page) {
        listInFlight.value = false
        await load()
        return
      }
    }
  } catch {
    error.value = '问题记录加载失败'
    rows.value = []
    total.value = 0
  } finally {
    loading.value = false
    listInFlight.value = false
  }
}

async function loadTaskOptions() {
  if (taskOptionsLoaded.value || taskOptionsLoading.value) return
  taskOptionsLoading.value = true
  try {
    await projectStore.load(true)
    const groups = await Promise.all(
      projectStore.projects.map(async (project) => {
        try {
          const tasks = await taskApi.list(project.id)
          return tasks.map<TaskOption>((task) => ({
            id: Number(task.id),
            title: task.title,
            projectId: Number(project.id),
            projectName: project.name,
          }))
        } catch {
          return []
        }
      }),
    )
    taskOptions.value = groups.flat()
    taskOptionsLoaded.value = true
  } finally {
    taskOptionsLoading.value = false
  }
}

function selectTask(option: TaskOption) {
  draft.value.taskId = option.id
  taskSearch.value = ''
}

function clearTask() {
  draft.value.taskId = null
  taskSearch.value = ''
}

function returnToList() {
  const returnIssueId = editingId.value
  const returnToDetail = route.query.from === 'detail' && viewMode.value === 'edit' && returnIssueId
  error.value = ''
  viewMode.value = 'list'
  editingId.value = null
  draft.value = empty()
  timeline.value = []
  localHits.value = []
  localQuery.value = ''
  taskSearch.value = ''
  if (returnToDetail) {
    void router.push(`/issues/${returnIssueId}`)
    return
  }
  if (route.query.new) {
    const next = { ...route.query }
    delete next.new
    void router.replace({ query: next })
  }
}

function beginCreate() {
  error.value = ''
  viewMode.value = 'create'
  editingId.value = null
  draft.value = empty()
  timeline.value = []
  localHits.value = []
  taskSearch.value = ''
  void loadTaskOptions()
}

async function edit(item: Issue) {
  error.value = ''
  timeline.value = []
  viewMode.value = 'edit'
  editingId.value = item.id
  draft.value = {
    title: item.title,
    occurredAt: item.occurredAt,
    systemName: item.systemName,
    environment: item.environment,
    symptom: item.symptom,
    impact: item.impact,
    steps: item.steps,
    rootCause: item.rootCause,
    resolution: item.resolution,
    reviewAction: item.reviewAction,
    status: item.status,
    taskId: item.taskId,
    localRef: item.localRef,
  }
  void loadTaskOptions()
  try {
    const detail = await workbenchApi.issue(item.id)
    if (editingId.value === item.id) timeline.value = detail.timeline
  } catch {
    if (editingId.value === item.id) error.value = '处理时间线加载失败，请返回列表后重新打开'
  }
}

async function save() {
  if (saving.value) return
  if (draft.value.taskId != null && (!Number.isInteger(draft.value.taskId) || draft.value.taskId < 1)) {
    error.value = '关联任务 ID 需要填写正整数'
    return
  }
  saving.value = true
  error.value = ''
  const wantsTraceAfterCreate = route.query.trace === '1'
  try {
    if (viewMode.value === 'edit' && editingId.value) {
      await workbenchApi.updateIssue(editingId.value, draft.value)
    } else {
      const created = await workbenchApi.createIssue(draft.value)
      if (wantsTraceAfterCreate) {
        await router.replace(`/assistant?issue=${created.id}`)
        return
      }
    }
    returnToList()
    await load()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '保存失败'
  } finally {
    saving.value = false
  }
}

async function remove(id: number) {
  if (!window.confirm('删除这条问题记录？')) return
  try {
    await workbenchApi.deleteIssue(id)
    await load()
  } catch {
    error.value = '删除失败'
  }
}

async function findLocal() {
  if (!bridge) return
  try {
    localHits.value = await bridge.localSearch(localQuery.value)
  } catch {
    error.value = '本地索引不可用'
  }
}

function openTask(item: Issue) {
  if (!item.taskId || !item.projectId) return
  void router.push(`/p/${item.projectId}/task/${item.taskId}?from=/issues/${item.id}`)
}

function openLocalNote(item: Issue) {
  if (!item.localRef || !bridge) return
  void router.push({
    path: '/local-library',
    query: { note: item.localRef, from: `/issues/${item.id}` },
  })
}

async function openFromQuery() {
  if (route.query.new === '1') {
    beginCreate()
    return
  }
  const editId = Number(route.query.edit)
  if (Number.isInteger(editId) && editId > 0 && editingId.value !== editId) {
    try {
      const detail = await workbenchApi.issue(editId)
      await edit(detail.issue)
      timeline.value = detail.timeline
    } catch {
      error.value = '待编辑的问题加载失败'
    }
  }
}

const hasFilters = computed(() => Boolean(systemName.value || status.value || from.value || to.value))

function resetFilters() {
  systemName.value = status.value = from.value = to.value = ''
  applyFilters()
}

function applyFilters() {
  if (from.value && to.value && from.value > to.value) {
    error.value = '结束日期不能早于开始日期'
    return
  }
  page.value = 1
  void load()
}

function goPrev() {
  if (page.value <= 1 || listInFlight.value) return
  page.value -= 1
  void load()
}

function goNext() {
  if (page.value >= totalPages.value || listInFlight.value) return
  page.value += 1
  void load()
}

watch(
  () => route.query.new,
  (value) => {
    if (value === '1' && !showingForm.value) beginCreate()
  },
)

function onStewardChanged(): void {
  if (!showingForm.value) void load()
}

onMounted(async () => {
  window.addEventListener('workbench:steward-changed', onStewardChanged)
  await openFromQuery()
  if (!showingForm.value) await load()
})

onBeforeUnmount(() => {
  window.removeEventListener('workbench:steward-changed', onStewardChanged)
})
</script>

<template>
  <div ref="viewport" class="h-full overflow-y-auto">
    <div class="page records space-y-5">
      <header class="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 class="text-2xl font-bold">线上问题记录</h1>
          <p class="text-sm text-[var(--text-muted)]">跟踪排查进度和复盘动作，敏感日志请保留在本地。</p>
        </div>
        <div v-if="!showingForm" class="flex flex-wrap items-center gap-2">
          <button
            class="rounded border border-[var(--border)] bg-[var(--bg-surface)] px-4 py-2 text-sm text-[var(--text)]"
            @click="router.push('/assistant')"
          >
            <Sparkles :size="15" />排查助手
          </button>
          <button
            class="rounded bg-[var(--accent)] px-4 py-2 text-sm text-[var(--accent-contrast)]"
            @click="beginCreate"
          >
            <Plus :size="16" />新增问题
          </button>
        </div>
      </header>

      <p v-if="error && !showingForm" role="alert" class="text-[var(--danger)]">{{ error }}</p>

      <template v-if="!showingForm">
        <form class="panel filters" @submit.prevent="applyFilters">
          <input
            v-model="systemName"
            placeholder="系统"
            aria-label="筛选系统"
            class="min-w-[8rem] flex-1 rounded border p-2 bg-[var(--bg-surface)]"
          />
          <select v-model="status" aria-label="筛选状态" class="rounded border p-2 bg-[var(--bg-surface)]">
            <option value="">全部状态</option>
            <option value="investigating">排查中</option>
            <option value="resolved">已解决</option>
            <option value="review">待跟进</option>
          </select>
          <input
            v-model="from"
            type="date"
            aria-label="开始日期"
            class="rounded border p-2 bg-[var(--bg-surface)]"
          />
          <input
            v-model="to"
            type="date"
            aria-label="结束日期"
            class="rounded border p-2 bg-[var(--bg-surface)]"
          />
          <button class="rounded border px-4" :disabled="listInFlight" type="submit">
            <SlidersHorizontal :size="15" />筛选
          </button>
          <button
            v-if="hasFilters"
            type="button"
            class="rounded border px-3"
            :disabled="listInFlight"
            @click="resetFilters"
          >
            <RotateCcw :size="14" />重置
          </button>
        </form>

        <section class="panel space-y-4">
          <div class="flex flex-wrap items-center justify-between gap-2">
            <h2 class="font-semibold">问题列表</h2>
            <span class="text-xs text-[var(--text-muted)]">{{ pageLabel }}</span>
          </div>

          <div v-if="loading" role="status" aria-label="正在加载" class="space-y-5 py-4">
            <Skeleton v-for="i in 4" :key="i" :width="i % 2 ? '76%' : '95%'" />
          </div>
          <button v-else-if="error && !rows.length" class="text-accent" @click="load">重新加载</button>
          <EmptyState
            v-else-if="!rows.length"
            class="border-none shadow-none"
            :variant="hasFilters ? 'filter' : 'empty'"
            :title="hasFilters ? '没有匹配的记录' : '暂无问题记录'"
            :hint="hasFilters ? '试试更宽的筛选条件。' : '可以手动添加，也可以通过 AI 助手录入。'"
            :cta="hasFilters ? '清除筛选' : '新增问题'"
            @action="hasFilters ? resetFilters() : beginCreate()"
          />

          <article
            v-for="item in rows"
            v-else
            :key="item.id"
            class="record-row flex flex-wrap items-center justify-between gap-3"
          >
            <div class="min-w-0 flex-1 basis-80">
              <div class="flex flex-wrap items-center gap-3">
                <Tag
                  :label="statuses[item.status]?.label || item.status"
                  :color="statuses[item.status]?.color || 'gray'"
                />
                <button
                  class="text-left font-semibold hover:text-[var(--accent)]"
                  @click="router.push(`/issues/${item.id}`)"
                >
                  {{ item.title }}
                </button>
                <span class="text-xs text-muted">{{ item.systemName || '未分类' }}</span>
              </div>
              <p class="my-2 line-clamp-2 text-sm">
                下一步 · {{ item.reviewAction || item.resolution || '继续排查' }}
              </p>
              <p class="text-xs text-muted">
                {{ item.occurredAt ? displayDate(item.occurredAt) : '时间未填' }} · 发生
                {{ item.occurrenceCount ?? 1 }} 次
                <span v-if="item.lastSeenAt"> · 最近 {{ displayDate(item.lastSeenAt) }}</span>
              </p>
            </div>
            <div class="flex flex-wrap items-center gap-4 text-[13px] text-accent">
              <button @click="router.push(`/issues/${item.id}`)">查看详情</button>
              <button @click="edit(item)">编辑</button>
              <button v-if="item.taskId && item.projectId" @click="openTask(item)">
                关联任务
              </button>
              <button v-if="item.localRef && bridge" @click="openLocalNote(item)">本地笔记</button>
              <span v-else-if="item.localRef">仅本机可打开</span>
              <button class="text-[var(--danger)]" @click="remove(item.id)">删除</button>
            </div>
          </article>

          <div
            v-if="total > PAGE_SIZE || page > 1"
            class="flex flex-wrap items-center justify-between gap-2 border-t border-[var(--border)] pt-3"
          >
            <span class="text-xs text-[var(--text-muted)]">{{ pageLabel }}</span>
            <div class="flex gap-2">
              <button
                class="rounded border px-3 py-1.5 text-sm"
                :disabled="page <= 1 || listInFlight"
                @click="goPrev"
              >
                上一页
              </button>
              <button
                class="rounded border px-3 py-1.5 text-sm"
                :disabled="page >= totalPages || listInFlight"
                @click="goNext"
              >
                下一页
              </button>
            </div>
          </div>
        </section>
      </template>

      <section v-else class="panel">
        <div class="mb-5 flex items-center justify-between gap-2 border-b border-line pb-4">
          <h2 class="font-semibold">{{ formTitle }}</h2>
          <button class="text-sm text-[var(--text-muted)]" @click="returnToList">返回列表</button>
        </div>
        <div class="editor-grid">
          <label
            >标题 *
            <input
              v-model="draft.title"
              placeholder="标题"
              aria-label="标题"
              class="rounded border p-2 bg-[var(--bg-surface)]"
            />
          </label>
          <label
            >发生时间
            <input
              v-model="draft.occurredAt"
              type="datetime-local"
              aria-label="发生时间"
              class="rounded border p-2 bg-[var(--bg-surface)]"
            />
          </label>
          <label
            >系统
            <input
              v-model="draft.systemName"
              placeholder="系统"
              aria-label="系统"
              class="rounded border p-2 bg-[var(--bg-surface)]"
            />
          </label>
          <label
            >环境
            <input
              v-model="draft.environment"
              placeholder="环境"
              aria-label="环境"
              class="rounded border p-2 bg-[var(--bg-surface)]"
            />
          </label>
          <label
            >现象
            <textarea
              v-model="draft.symptom"
              placeholder="现象"
              aria-label="现象"
              class="rounded border p-2 bg-[var(--bg-surface)]"
            />
          </label>
          <label
            >影响
            <textarea
              v-model="draft.impact"
              placeholder="影响"
              aria-label="影响"
              class="rounded border p-2 bg-[var(--bg-surface)]"
            />
          </label>
          <label
            >排查步骤
            <textarea
              v-model="draft.steps"
              placeholder="排查步骤"
              aria-label="排查步骤"
              class="rounded border p-2 bg-[var(--bg-surface)]"
            />
          </label>
          <label
            >根因
            <textarea
              v-model="draft.rootCause"
              placeholder="根因（可留空）"
              aria-label="根因"
              class="rounded border p-2 bg-[var(--bg-surface)]"
            />
          </label>
          <label
            >处理办法
            <textarea
              v-model="draft.resolution"
              placeholder="处理办法"
              aria-label="处理办法"
              class="rounded border p-2 bg-[var(--bg-surface)]"
            />
          </label>
          <label
            >复盘动作
            <textarea
              v-model="draft.reviewAction"
              placeholder="复盘动作 / 下一步"
              aria-label="复盘动作"
              class="rounded border p-2 bg-[var(--bg-surface)]"
            />
          </label>
          <label
            >状态
            <select v-model="draft.status" aria-label="状态" class="rounded border p-2 bg-[var(--bg-surface)]">
              <option value="investigating">排查中</option>
              <option value="resolved">已解决</option>
              <option value="review">待跟进</option>
            </select>
          </label>
          <div class="association-picker">
            <span class="picker-label">关联任务 / 需求</span>
            <div v-if="selectedTask" class="selected-association">
              <span><strong>{{ selectedTask.title }}</strong> · {{ selectedTask.projectName }}</span>
              <button type="button" @click="clearTask">清除关联</button>
            </div>
            <div v-else class="picker-search">
              <input
                v-model="taskSearch"
                :disabled="taskOptionsLoading"
                placeholder="搜索任务或需求标题、项目"
                aria-label="搜索关联任务或需求"
                class="min-w-0 flex-1 rounded border p-2 bg-[var(--bg-surface)]"
              />
              <span class="text-xs text-[var(--text-muted)]">
                {{ taskOptionsLoading ? '读取中…' : `${filteredTaskOptions.length} 个可选` }}
              </span>
            </div>
            <div
              v-if="!selectedTask && (taskSearch || !taskOptionsLoading)"
              class="association-options"
              role="listbox"
              aria-label="关联任务候选项"
            >
              <button
                v-for="option in filteredTaskOptions"
                :key="option.id"
                type="button"
                role="option"
                @click="selectTask(option)"
              >
                <span>{{ option.title }}</span>
                <small>{{ option.projectName }}</small>
              </button>
              <p v-if="!filteredTaskOptions.length && !taskOptionsLoading" class="picker-empty">
                {{ taskSearch ? '没有匹配的任务或需求' : '项目里还没有任务；可先留空，稍后再关联。' }}
              </p>
            </div>
          </div>
        </div>
        <div v-if="bridge" class="mt-3">
          <div class="flex flex-wrap gap-2">
            <input
              v-model="localQuery"
              placeholder="搜索本地笔记后关联"
              class="min-w-[12rem] flex-1 rounded border p-2 bg-[var(--bg-surface)]"
            />
            <button class="rounded border px-3" @click="findLocal">查找</button>
          </div>
          <button
            v-for="hit in localHits"
            :key="hit.id"
            class="mr-3 mt-2 text-sm text-[var(--accent)]"
            @click="draft.localRef = hit.id"
          >
            {{ hit.title }} · {{ hit.root }}/{{ hit.relativePath }}
          </button>
          <p v-if="draft.localRef" class="text-xs">已关联本机笔记</p>
        </div>
        <p class="mt-3 text-xs text-[var(--text-muted)]">云端记录请勿填写令牌、客户数据、完整日志或本地路径。</p>
        <div v-if="timeline.length" class="mt-4 rounded border border-[var(--border)] p-3">
          <h3 class="mb-2 text-sm font-semibold">处理时间线</h3>
          <ul class="space-y-1 text-sm">
            <li v-for="entry in timeline" :key="entry.id">
              <span class="text-[var(--text-muted)]">{{ entry.createdAt }} · {{ entry.kind }}</span> —
              {{ entry.content }}
            </li>
          </ul>
        </div>
        <p v-if="error" role="alert" class="mt-3">{{ error }}</p>
        <div class="mt-5 flex flex-wrap items-center gap-3 border-t border-line pt-4">
          <button
            class="rounded bg-[var(--accent)] px-4 py-2 text-[var(--accent-contrast)]"
            :disabled="saving || !draft.title.trim()"
            @click="save"
          >
            {{ saving ? '保存中…' : '保存' }}
          </button>
          <button class="rounded border px-4 py-2" :disabled="saving" @click="returnToList">取消</button>
          <span class="text-xs text-muted" v-if="!draft.title.trim()">请填写问题标题</span>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.association-picker {
  display: grid;
  gap: 8px;
  align-content: start;
}
.picker-label {
  color: var(--text-muted);
  font-size: 13px;
  font-weight: 600;
}
.picker-search,
.selected-association {
  display: flex;
  align-items: center;
  gap: 10px;
}
.selected-association {
  justify-content: space-between;
  min-height: 42px;
  padding: 8px 10px;
  border: 1px solid var(--accent-soft);
  border-radius: 9px;
  background: var(--accent-soft);
  color: var(--text);
  font-size: 13px;
}
.selected-association button {
  flex: none;
  color: var(--accent);
  font-size: 12px;
  font-weight: 600;
}
.association-options {
  max-height: 180px;
  overflow-y: auto;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: var(--bg-surface);
}
.association-options button {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  width: 100%;
  padding: 9px 11px;
  border-bottom: 1px solid var(--border);
  color: var(--text-strong);
  font-size: 12.5px;
  text-align: left;
}
.association-options button:hover {
  background: var(--bg-hover);
  color: var(--accent);
}
.association-options button:last-of-type {
  border-bottom: 0;
}
.association-options small {
  flex: none;
  color: var(--text-faint);
  font-size: 11px;
}
.picker-empty {
  padding: 12px;
  color: var(--text-muted);
  font-size: 12px;
}
@media (max-width: 640px) {
  .selected-association,
  .picker-search {
    align-items: flex-start;
    flex-direction: column;
  }
  .association-options button {
    align-items: flex-start;
    flex-direction: column;
    gap: 2px;
  }
}
</style>
