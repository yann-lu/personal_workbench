<script setup lang="ts">
import EmptyState from '@/shared/ui/EmptyState.vue'
import Skeleton from '@/shared/ui/Skeleton.vue'
import { Plus, SlidersHorizontal, RotateCcw } from 'lucide-vue-next'
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useProjectStore } from '@/entities/project/store'
import { useFieldStore } from '@/entities/field/store'
import { useTaskStore } from '@/entities/task/store'
import { useToastStore } from '@/shared/ui/toast-store'
import {
  workbenchApi,
  type Requirement,
  type RequirementDetail,
  type RequirementInput,
} from '@/entities/workbench/api'
import { getDesktopBridge, type LocalHit } from '@/shared/lib/desktop'
import { renderMarkdown } from '@/shared/lib/markdown'

const PAGE_SIZE = 20

const router = useRouter()
const route = useRoute()
const projects = useProjectStore()
const fieldStore = useFieldStore()
const taskStore = useTaskStore()
const toastStore = useToastStore()
const bridge = getDesktopBridge()

const rows = ref<Requirement[]>([])
const total = ref(0)
const page = ref(1)
const loading = ref(false)
const error = ref('')
const saving = ref(false)
const deleting = ref(false)
const projectId = ref<number | ''>('')
const keyword = ref('')
const detail = ref<RequirementDetail | null>(null)
const detailLoading = ref(false)
const sourceBack = computed(() => {
  const from = route.query.from
  if (typeof from !== 'string' || !from.startsWith('/') || from.startsWith('//')) return null
  return { path: from, label: from.startsWith('/issues/') ? '返回问题' : '返回来源' }
})

type ViewMode = 'list' | 'detail' | 'create' | 'edit'
const viewMode = ref<ViewMode>('list')
const viewport = ref<HTMLElement>()
watch(viewMode, () => viewport.value?.scrollTo({ top: 0 }))

const editingTaskId = ref<number | null>(null)
const localQuery = ref('')
const localHits = ref<LocalHit[]>([])

const empty = (): RequirementInput => ({
  projectId: Number(route.query.projectId) || 0,
  title: '',
  background: '',
  goal: '',
  acceptance: '',
  nextStep: '',
  relatedDocs: '',
  externalUrl: '',
  localRef: null,
  statusOptionId: '',
})

const draft = ref<RequirementInput>(empty())
const listInFlight = ref(false)
const statusOptions = computed(() => {
  if (!draft.value.projectId) return []
  return fieldStore
    .fields(String(draft.value.projectId))
    .find((field) => field.isBuiltin && field.name === 'status')?.options || []
})

const totalPages = computed(() => Math.max(1, Math.ceil(total.value / PAGE_SIZE)))
const pageLabel = computed(() => `第 ${page.value} / ${totalPages.value} 页，共 ${total.value} 条`)
const showingForm = computed(() => viewMode.value === 'create' || viewMode.value === 'edit')
const showingDetail = computed(() => viewMode.value === 'detail')
const hasTemplateFields = computed(() => {
  const d = detail.value
  if (!d) return false
  return Boolean(d.background || d.goal || d.acceptance || d.nextStep || d.relatedDocs)
})
const detailMarkdown = computed(() => detail.value?.markdown?.trim() || '')
const showMarkdownBody = computed(() => !hasTemplateFields.value && Boolean(detailMarkdown.value))
const detailMarkdownHtml = computed(() => (showMarkdownBody.value ? renderMarkdown(detailMarkdown.value) : ''))

function listParams() {
  return {
    projectId: projectId.value || undefined,
    q: keyword.value || undefined,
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
    const data = await workbenchApi.requirementsPage(listParams())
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
    error.value = '需求加载失败'
    rows.value = []
    total.value = 0
  } finally {
    loading.value = false
    listInFlight.value = false
  }
}

async function loadStatusOptions(projectId: number) {
  if (!projectId) return
  try {
    await fieldStore.loadFor(String(projectId))
  } catch {
    // 状态未加载时仍可保留已选值，不阻断需求编辑。
  }
}

async function openDetail(taskId: number) {
  viewMode.value = 'detail'
  editingTaskId.value = taskId
  detailLoading.value = true
  error.value = ''
  try {
    const result = await workbenchApi.requirementDetail(taskId)
    if (editingTaskId.value !== taskId || route.name !== 'requirements') return
    detail.value = result
    void router.replace({
      name: 'requirements',
      params: { taskId: String(taskId) },
      query: route.query.from ? { from: String(route.query.from) } : undefined,
    })
  } catch {
    if (editingTaskId.value !== taskId) return
    error.value = '详情加载失败'
    detail.value = null
  } finally {
    if (editingTaskId.value === taskId) detailLoading.value = false
  }
}

function returnToList() {
  const returnSource = sourceBack.value
  if (returnSource && viewMode.value === 'detail') {
    void router.push(returnSource.path)
    return
  }
  error.value = ''
  viewMode.value = 'list'
  editingTaskId.value = null
  detail.value = null
  draft.value = empty()
  localHits.value = []
  localQuery.value = ''
  if (route.query.new) {
    const next = { ...route.query }
    delete next.new
    void router.replace({ query: next })
  } else if (route.params.taskId) {
    void router.replace({ name: 'requirements', params: { taskId: '' } })
  }
  void load()
}

function beginCreate() {
  error.value = ''
  viewMode.value = 'create'
  editingTaskId.value = null
  detail.value = null
  draft.value = empty()
  if (draft.value.projectId) void loadStatusOptions(draft.value.projectId)
}

async function beginEditFromDetail() {
  if (!detail.value) return
  viewMode.value = 'edit'
  editingTaskId.value = detail.value.taskId
  draft.value = {
    projectId: detail.value.projectId,
    title: detail.value.title,
    background: detail.value.background,
    goal: detail.value.goal,
    acceptance: detail.value.acceptance,
    nextStep: detail.value.nextStep || '',
    relatedDocs: detail.value.relatedDocs,
    externalUrl: detail.value.requirementUrl || '',
    localRef: detail.value.localRef,
    statusOptionId: detail.value.statusOptionId || '',
  }
  void loadStatusOptions(draft.value.projectId)
}

async function save() {
  if (saving.value) return
  saving.value = true
  error.value = ''
  try {
    if (viewMode.value === 'edit' && editingTaskId.value) {
      await workbenchApi.updateRequirementFull(editingTaskId.value, draft.value)
      await openDetail(editingTaskId.value)
    } else {
      const created = await workbenchApi.createRequirement(draft.value)
      await openDetail(created.taskId)
    }
  } catch (e) {
    error.value = e instanceof Error ? e.message : '保存失败'
  } finally {
    saving.value = false
  }
}

async function removeRequirement() {
  if (!detail.value || deleting.value) return
  if (!window.confirm(`删除需求「${detail.value.title}」？关联任务会一并删除，此操作不可撤销。`)) return
  deleting.value = true
  error.value = ''
  try {
    await taskStore.remove(String(detail.value.taskId))
    toastStore.success('需求已删除')
    viewMode.value = 'list'
    editingTaskId.value = null
    detail.value = null
    await router.replace({ name: 'requirements', params: { taskId: '' } })
    await load()
  } catch {
    error.value = '需求删除失败，请稍后重试'
  } finally {
    deleting.value = false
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

function openLinkedIssue(issueId: number) {
  if (!detail.value) return
  void router.push(`/issues/${issueId}?from=/requirements/${detail.value.taskId}`)
}

function openLinkedTask(taskId: number) {
  if (!detail.value) return
  void router.push(`/p/${detail.value.projectId}/task/${taskId}?from=/requirements/${detail.value.taskId}`)
}

function openLocalNote() {
  if (!detail.value?.localRef || !bridge) return
  void router.push({
    path: '/local-library',
    query: { note: detail.value.localRef, from: `/requirements/${detail.value.taskId}` },
  })
}

const hasFilters = computed(() => Boolean(projectId.value || keyword.value))

function resetFilters() {
  projectId.value = keyword.value = ''
  applyFilters()
}

function applyFilters() {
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
  () => route.params.taskId,
  (id) => {
    if (route.name !== 'requirements') return
    if (!id && viewMode.value === 'detail') returnToList()
    else if (id && viewMode.value === 'list') {
      void openDetail(Number(id))
    }
  },
)

watch(
  () => draft.value.projectId,
  (id) => {
    if (id) void loadStatusOptions(id)
  },
)

function onStewardChanged(): void {
  if (showingForm.value) return
  if (showingDetail.value && route.params.taskId) {
    void openDetail(Number(route.params.taskId))
  } else {
    void load()
  }
}

onMounted(async () => {
  window.addEventListener('workbench:steward-changed', onStewardChanged)
  try {
    await projects.load()
  } catch {
    error.value = '项目加载失败，请刷新后重试'
    return
  }
  if (route.query.new === '1') {
    beginCreate()
  } else if (route.params.taskId) await openDetail(Number(route.params.taskId))
  else void load()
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
          <h1 class="text-2xl font-bold">需求任务</h1>
          <p class="text-sm text-[var(--text-muted)]">与项目任务共享状态，支持通过 AI 助手录入需求。</p>
        </div>
        <button
          v-if="!showingForm && !showingDetail"
          class="rounded bg-[var(--accent)] px-4 py-2 text-sm text-[var(--accent-contrast)]"
          @click="beginCreate"
        >
          <Plus :size="16" />新增需求
        </button>
      </header>

      <p v-if="error && !showingForm" role="alert" class="text-[var(--danger)]">{{ error }}</p>

      <template v-if="viewMode === 'list'">
        <form class="panel filters" @submit.prevent="applyFilters">
          <select v-model="projectId" aria-label="筛选项目" class="rounded border p-2 bg-[var(--bg-surface)]">
            <option value="">全部项目</option>
            <option v-for="p in projects.active" :key="p.id" :value="Number(p.id)">{{ p.name }}</option>
          </select>
          <input
            v-model="keyword"
            placeholder="标题 / 下一步"
            aria-label="关键词"
            class="min-w-[10rem] flex-1 rounded border p-2 bg-[var(--bg-surface)]"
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
            <h2 class="font-semibold">需求列表</h2>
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
            :title="hasFilters ? '没有匹配的记录' : '暂无需求记录'"
            :hint="hasFilters ? '试试更宽的筛选条件。' : '可以手动添加，也可以通过 AI 助手录入。'"
            :cta="hasFilters ? '清除筛选' : '新增需求'"
            @action="hasFilters ? resetFilters() : beginCreate()"
          />

          <article
            v-for="item in rows"
            v-else
            :key="item.taskId"
            class="record-row cursor-pointer hover:text-accent"
            tabindex="0"
            role="button"
            @keydown.enter="openDetail(item.taskId)"
            @click="openDetail(item.taskId)"
          >
            <h3 class="font-semibold text-[var(--accent)]">{{ item.title }}</h3>
            <p class="mt-1 text-sm text-[var(--text-muted)]">
              {{ item.projectName }} · {{ item.statusName || '状态未设' }} · 下一步：{{
                item.nextStep || '待补充'
              }}
            </p>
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

      <section v-else-if="showingDetail" class="record-detail space-y-4 panel">
        <div class="flex flex-wrap items-center justify-between gap-2">
          <button class="text-sm text-[var(--text-muted)]" @click="returnToList">
            ← {{ sourceBack?.label || '返回列表' }}
          </button>
          <div v-if="detail && !detailLoading" class="flex gap-2">
            <button class="rounded border px-3 py-1.5 text-sm" @click="beginEditFromDetail">编辑</button>
            <button
              class="rounded border px-3 py-1.5 text-sm text-[var(--danger)]"
              :disabled="deleting"
              @click="removeRequirement"
            >
              {{ deleting ? '删除中…' : '删除' }}
            </button>
            <a
              v-if="detail?.requirementUrl"
              :href="detail.requirementUrl"
              target="_blank"
              rel="noopener noreferrer"
              class="rounded border px-3 py-1.5 text-sm text-[var(--accent)]"
              >打开需求链接</a
            >
          </div>
        </div>
        <Skeleton v-if="detailLoading" height="100px" />
        <button v-else-if="error && editingTaskId" class="text-accent" @click="openDetail(editingTaskId)">
          重新加载
        </button>
        <template v-else-if="detail">
          <h2 class="text-xl font-bold">{{ detail.title }}</h2>
          <p class="text-sm text-[var(--text-muted)]">
            {{ detail.projectName }} · {{ detail.statusName || '状态未设' }}
          </p>
          <div v-if="showMarkdownBody" class="md-body" v-html="detailMarkdownHtml" />
          <dl v-else class="grid gap-3 text-sm md:grid-cols-2">
            <div class="md:col-span-2">
              <dt class="font-semibold">需求链接</dt>
              <dd class="mt-1 break-all">{{ detail.requirementUrl || '未填写' }}</dd>
            </div>
            <div>
              <dt class="font-semibold">背景</dt>
              <dd class="mt-1 whitespace-pre-wrap">{{ detail.background || '待补充' }}</dd>
            </div>
            <div>
              <dt class="font-semibold">目标</dt>
              <dd class="mt-1 whitespace-pre-wrap">{{ detail.goal || '待补充' }}</dd>
            </div>
            <div>
              <dt class="font-semibold">验收条件</dt>
              <dd class="mt-1 whitespace-pre-wrap">{{ detail.acceptance || '待补充' }}</dd>
            </div>
            <div>
              <dt class="font-semibold">下一步</dt>
              <dd class="mt-1 whitespace-pre-wrap">{{ detail.nextStep || '待补充' }}</dd>
            </div>
            <div class="md:col-span-2">
              <dt class="font-semibold">关联文档</dt>
              <dd class="mt-1 whitespace-pre-wrap">{{ detail.relatedDocs || '无' }}</dd>
            </div>
          </dl>
          <div v-if="detail.linkedIssues.length" class="rounded border border-[var(--border)] p-3">
            <h3 class="mb-2 text-sm font-semibold">关联问题</h3>
            <button
              v-for="issue in detail.linkedIssues"
              :key="issue.id"
              class="mr-3 block text-left text-sm text-[var(--accent)]"
              @click="openLinkedIssue(issue.id)"
            >
              {{ issue.title }} <span class="text-[var(--text-muted)]">({{ issue.context }})</span>
            </button>
          </div>
          <div v-if="detail.linkedTasks.length" class="rounded border border-[var(--border)] p-3">
            <h3 class="mb-2 text-sm font-semibold">子任务</h3>
            <button
              v-for="task in detail.linkedTasks"
              :key="task.id"
              class="mr-3 block text-left text-sm text-[var(--accent)]"
              @click="openLinkedTask(task.id)"
            >
              {{ task.title }}
            </button>
          </div>
          <div class="flex flex-wrap gap-3 text-sm">
            <button v-if="detail.localRef && bridge" @click="openLocalNote">打开关联本地笔记</button>
            <span v-else-if="detail.localRef" class="text-[var(--text-muted)]">关联笔记仅桌面端可打开</span>
            <button @click="openLinkedTask(detail.taskId)">在项目任务中打开</button>
            <button @click="router.push(`/issues?taskId=${detail.taskId}&new=1`)">记录问题</button>
          </div>
        </template>
      </section>

      <section v-else class="panel">
        <div class="mb-5 flex items-center justify-between gap-2 border-b border-line pb-4">
          <h2 class="font-semibold">{{ viewMode === 'edit' ? '编辑需求' : '新增需求' }}</h2>
          <button class="text-sm text-[var(--text-muted)]" :disabled="saving" @click="returnToList">取消</button>
        </div>
        <div class="editor-grid">
          <label
            >所属项目 *
            <select
              v-model.number="draft.projectId"
              aria-label="所属项目"
              class="rounded border p-2 bg-[var(--bg-surface)]"
              :disabled="viewMode === 'edit'"
            >
              <option :value="0">选择项目</option>
              <option v-for="p in projects.active" :key="p.id" :value="Number(p.id)">{{ p.name }}</option>
            </select>
          </label>
          <label
            >标题 *
            <input
              v-model="draft.title"
              placeholder="需求标题"
              aria-label="标题"
              class="rounded border p-2 bg-[var(--bg-surface)]"
            />
          </label>
          <label
            >背景
            <textarea
              v-model="draft.background"
              placeholder="背景"
              aria-label="背景"
              class="rounded border p-2 bg-[var(--bg-surface)]"
            />
          </label>
          <label
            >目标
            <textarea
              v-model="draft.goal"
              placeholder="目标"
              aria-label="目标"
              class="rounded border p-2 bg-[var(--bg-surface)]"
            />
          </label>
          <label
            >验收条件
            <textarea
              v-model="draft.acceptance"
              placeholder="验收条件"
              aria-label="验收条件"
              class="rounded border p-2 bg-[var(--bg-surface)]"
            />
          </label>
          <label
            >下一步
            <textarea
              v-model="draft.nextStep"
              placeholder="下一步"
              aria-label="下一步"
              class="rounded border p-2 bg-[var(--bg-surface)]"
            />
          </label>
          <label class="md:col-span-2"
            >关联文档
            <textarea
              v-model="draft.relatedDocs"
              placeholder="关联文档（标题或链接摘要）"
              aria-label="关联文档"
              class="rounded border p-2 bg-[var(--bg-surface)]"
            />
          </label>
          <label class="md:col-span-2"
            >需求链接
            <input
              v-model="draft.externalUrl"
              placeholder="外部需求链接（HTTPS；AI 通道可存 http）"
              aria-label="需求链接"
              class="rounded border p-2 bg-[var(--bg-surface)]"
            />
          </label>
          <label>
            状态
            <select
              v-model="draft.statusOptionId"
              aria-label="状态"
              class="rounded border p-2 bg-[var(--bg-surface)]"
              :disabled="!draft.projectId"
            >
              <option value="">状态未设</option>
              <option v-for="option in statusOptions" :key="option.id" :value="option.id">
                {{ option.name }}
              </option>
            </select>
          </label>
        </div>
        <div v-if="bridge" class="mt-3 space-y-2">
          <div class="flex gap-2">
            <input
              v-model="localQuery"
              placeholder="搜索本地笔记"
              class="flex-1 rounded border p-2 bg-[var(--bg-surface)]"
            />
            <button class="rounded border px-3" @click="findLocal">查找</button>
          </div>
          <button
            v-for="hit in localHits"
            :key="hit.id"
            class="block text-left text-sm text-[var(--accent)]"
            @click="draft.localRef = hit.id"
          >
            {{ hit.title }}
          </button>
        </div>
        <p class="mt-3 text-xs text-[var(--text-muted)]">请勿在云端填写令牌、客户数据或本机路径。</p>
        <p v-if="error" role="alert" class="mt-3">{{ error }}</p>
        <div class="mt-5 flex flex-wrap items-center gap-3 border-t border-line pt-4">
          <button
            class="rounded bg-[var(--accent)] px-4 py-2 text-[var(--accent-contrast)]"
            :disabled="saving || !draft.projectId || !draft.title.trim()"
            @click="save"
          >
            {{ saving ? '保存中…' : '保存' }}
          </button>
          <button class="rounded border px-4 py-2" :disabled="saving" @click="returnToList">取消</button>
          <span class="text-xs text-muted" v-if="!draft.title.trim() || !draft.projectId"
            >请选择项目并填写标题</span
          >
        </div>
      </section>
    </div>
  </div>
</template>
