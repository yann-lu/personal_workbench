<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useProjectStore } from '@/entities/project/store'
import {
  workbenchApi,
  type Requirement,
  type RequirementDetail,
  type RequirementInput,
} from '@/entities/workbench/api'
import { getDesktopBridge, type LocalHit } from '@/shared/lib/desktop'

const PAGE_SIZE = 20

const router = useRouter()
const route = useRoute()
const projects = useProjectStore()
const bridge = getDesktopBridge()

const rows = ref<Requirement[]>([])
const total = ref(0)
const page = ref(1)
const loading = ref(false)
const error = ref('')
const projectId = ref<number | ''>('')
const keyword = ref('')
const detail = ref<RequirementDetail | null>(null)
const detailLoading = ref(false)

type ViewMode = 'list' | 'detail' | 'create' | 'edit'
const viewMode = ref<ViewMode>('list')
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

const totalPages = computed(() => Math.max(1, Math.ceil(total.value / PAGE_SIZE)))
const pageLabel = computed(() => `第 ${page.value} / ${totalPages.value} 页，共 ${total.value} 条`)
const showingForm = computed(() => viewMode.value === 'create' || viewMode.value === 'edit')
const showingDetail = computed(() => viewMode.value === 'detail')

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

async function openDetail(taskId: number) {
  viewMode.value = 'detail'
  editingTaskId.value = taskId
  detailLoading.value = true
  error.value = ''
  try {
    detail.value = await workbenchApi.requirementDetail(taskId)
    void router.replace({ name: 'requirements', params: { taskId: String(taskId) } })
  } catch {
    error.value = '详情加载失败'
    detail.value = null
  } finally {
    detailLoading.value = false
  }
}

function returnToList() {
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
    void router.replace({ name: 'requirements' })
  }
}

function beginCreate() {
  viewMode.value = 'create'
  editingTaskId.value = null
  detail.value = null
  draft.value = empty()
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
}

async function save() {
  error.value = ''
  try {
    if (viewMode.value === 'edit' && editingTaskId.value) {
      await workbenchApi.updateRequirementFull(editingTaskId.value, draft.value)
      await openDetail(editingTaskId.value)
      viewMode.value = 'detail'
    } else {
      const created = await workbenchApi.createRequirement(draft.value)
      returnToList()
      await load()
      await openDetail(created.taskId)
    }
  } catch (e) {
    error.value = e instanceof Error ? e.message : '保存失败'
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
    if (id && viewMode.value === 'list') {
      void openDetail(Number(id))
    }
  },
)

onMounted(async () => {
  await projects.load()
  if (route.query.new === '1') beginCreate()
  else if (route.params.taskId) await openDetail(Number(route.params.taskId))
  else void load()
})
</script>

<template>
  <main class="h-full overflow-y-auto p-4 text-[var(--text)] sm:p-6">
    <div class="mx-auto max-w-[1000px] space-y-6">
      <header class="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 class="text-2xl font-bold">需求任务</h1>
          <p class="text-sm text-[var(--text-muted)]">复用现有任务与状态；AI 可通过 MCP/CLI 写入公司需求链接与结构化说明。</p>
        </div>
        <button
          v-if="!showingForm && !showingDetail"
          class="rounded bg-[var(--accent)] px-4 py-2 text-sm text-[var(--accent-contrast)]"
          @click="beginCreate"
        >
          新增需求
        </button>
      </header>

      <p v-if="error" role="alert" class="text-[var(--danger)]">{{ error }}</p>

      <template v-if="viewMode === 'list'">
        <div class="flex flex-wrap gap-2">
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
          <button class="rounded border px-3 py-2" :disabled="listInFlight" @click="applyFilters">筛选</button>
        </div>

        <section class="space-y-3">
          <div class="flex flex-wrap items-center justify-between gap-2">
            <h2 class="font-semibold">需求列表</h2>
            <span class="text-xs text-[var(--text-muted)]">{{ pageLabel }}</span>
          </div>
          <p v-if="loading" class="text-sm text-[var(--text-muted)]">加载中…</p>
          <p
            v-else-if="!rows.length"
            class="rounded-xl border border-dashed border-[var(--border)] p-6 text-center text-sm text-[var(--text-muted)]"
          >
            暂无需求。可点击「新增需求」或由 AI 助手记录。
          </p>
          <article
            v-for="item in rows"
            v-else
            :key="item.taskId"
            class="cursor-pointer rounded-xl border border-[var(--border)] p-4 hover:border-[var(--accent)]"
            @click="openDetail(item.taskId)"
          >
            <h3 class="font-semibold text-[var(--accent)]">{{ item.title }}</h3>
            <p class="mt-1 text-sm text-[var(--text-muted)]">
              {{ item.projectName }} · {{ item.statusName || '状态未设' }} · 下一步：{{ item.nextStep || '待补充' }}
            </p>
          </article>
          <div
            v-if="total > PAGE_SIZE || page > 1"
            class="flex flex-wrap items-center justify-between gap-2 border-t border-[var(--border)] pt-3"
          >
            <span class="text-xs text-[var(--text-muted)]">{{ pageLabel }}</span>
            <div class="flex gap-2">
              <button class="rounded border px-3 py-1.5 text-sm" :disabled="page <= 1 || listInFlight" @click="goPrev">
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

      <section v-else-if="showingDetail" class="space-y-4 rounded-xl border border-[var(--border)] p-4">
        <div class="flex flex-wrap items-center justify-between gap-2">
          <button class="text-sm text-[var(--text-muted)]" @click="returnToList">← 返回列表</button>
          <div class="flex gap-2">
            <button class="rounded border px-3 py-1.5 text-sm" @click="beginEditFromDetail">编辑</button>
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
        <p v-if="detailLoading" class="text-sm text-[var(--text-muted)]">加载详情…</p>
        <template v-else-if="detail">
          <h2 class="text-xl font-bold">{{ detail.title }}</h2>
          <p class="text-sm text-[var(--text-muted)]">
            {{ detail.projectName }} · {{ detail.statusName || detail.statusOptionId || '状态未设' }}
          </p>
          <dl class="grid gap-3 text-sm md:grid-cols-2">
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
              @click="router.push(`/issues?taskId=${detail.taskId}`)"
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
              @click="router.push(`/p/${detail.projectId}/task/${task.id}`)"
            >
              {{ task.title }}
            </button>
          </div>
          <div class="flex flex-wrap gap-3 text-sm">
            <button @click="router.push(`/p/${detail.projectId}/task/${detail.taskId}`)">在项目任务中打开</button>
            <button @click="router.push(`/issues?taskId=${detail.taskId}&new=1`)">记录问题</button>
          </div>
        </template>
      </section>

      <section v-else class="rounded-xl border border-[var(--border)] p-4">
        <div class="mb-3 flex items-center justify-between gap-2">
          <h2 class="font-semibold">{{ viewMode === 'edit' ? '编辑需求' : '新增需求' }}</h2>
          <button class="text-sm text-[var(--text-muted)]" @click="returnToList">取消</button>
        </div>
        <div class="grid gap-3 md:grid-cols-2">
          <select
            v-model.number="draft.projectId"
            aria-label="所属项目"
            class="rounded border p-2 bg-[var(--bg-surface)]"
            :disabled="viewMode === 'edit'"
          >
            <option :value="0">选择项目</option>
            <option v-for="p in projects.active" :key="p.id" :value="Number(p.id)">{{ p.name }}</option>
          </select>
          <input v-model="draft.title" placeholder="需求标题" aria-label="标题" class="rounded border p-2 bg-[var(--bg-surface)]" />
          <textarea v-model="draft.background" placeholder="背景" aria-label="背景" class="rounded border p-2 bg-[var(--bg-surface)]" />
          <textarea v-model="draft.goal" placeholder="目标" aria-label="目标" class="rounded border p-2 bg-[var(--bg-surface)]" />
          <textarea v-model="draft.acceptance" placeholder="验收条件" aria-label="验收条件" class="rounded border p-2 bg-[var(--bg-surface)]" />
          <textarea v-model="draft.nextStep" placeholder="下一步" aria-label="下一步" class="rounded border p-2 bg-[var(--bg-surface)]" />
          <textarea
            v-model="draft.relatedDocs"
            placeholder="关联文档（标题或链接摘要）"
            aria-label="关联文档"
            class="md:col-span-2 rounded border p-2 bg-[var(--bg-surface)]"
          />
          <input
            v-model="draft.externalUrl"
            placeholder="外部需求链接（HTTPS；AI 通道可存 http）"
            aria-label="需求链接"
            class="md:col-span-2 rounded border p-2 bg-[var(--bg-surface)]"
          />
          <input
            v-model="draft.statusOptionId"
            placeholder="状态选项 id（可选，与项目看板一致）"
            aria-label="状态选项"
            class="rounded border p-2 bg-[var(--bg-surface)]"
          />
        </div>
        <div v-if="bridge" class="mt-3 space-y-2">
          <div class="flex gap-2">
            <input v-model="localQuery" placeholder="搜索本地笔记" class="flex-1 rounded border p-2 bg-[var(--bg-surface)]" />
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
        <div class="mt-3 flex gap-2">
          <button
            class="rounded bg-[var(--accent)] px-4 py-2 text-[var(--accent-contrast)]"
            :disabled="!draft.projectId || !draft.title.trim()"
            @click="save"
          >
            保存
          </button>
          <button class="rounded border px-4 py-2" @click="returnToList">取消</button>
        </div>
      </section>
    </div>
  </main>
</template>