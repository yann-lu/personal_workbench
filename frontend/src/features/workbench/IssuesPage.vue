<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { workbenchApi, type Issue, type IssueInput, type IssueTimelineEntry } from '@/entities/workbench/api'
import { getDesktopBridge, type LocalHit } from '@/shared/lib/desktop'

const PAGE_SIZE = 20

const route = useRoute()
const router = useRouter()
const bridge = getDesktopBridge()
const rows = ref<Issue[]>([])
const total = ref(0)
const page = ref(1)
const loading = ref(false)
const error = ref('')
const systemName = ref('')
const status = ref('')
const from = ref('')
const to = ref('')
type ViewMode = 'list' | 'create' | 'edit'
const viewMode = ref<ViewMode>('list')
const editingId = ref<number | null>(null)
const localQuery = ref('')
const localHits = ref<LocalHit[]>([])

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

function returnToList() {
  viewMode.value = 'list'
  editingId.value = null
  draft.value = empty()
  timeline.value = []
  localHits.value = []
  localQuery.value = ''
  if (route.query.new) {
    const next = { ...route.query }
    delete next.new
    void router.replace({ query: next })
  }
}

function beginCreate() {
  viewMode.value = 'create'
  editingId.value = null
  draft.value = empty()
  timeline.value = []
  localHits.value = []
}

async function edit(item: Issue) {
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
  try {
    const detail = await workbenchApi.issue(item.id)
    timeline.value = detail.timeline
  } catch {
    timeline.value = []
  }
}

async function save() {
  error.value = ''
  try {
    if (viewMode.value === 'edit' && editingId.value) {
      await workbenchApi.updateIssue(editingId.value, draft.value)
    } else {
      await workbenchApi.createIssue(draft.value)
    }
    returnToList()
    await load()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '保存失败'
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

async function openLocal(id: string) {
  try {
    await bridge?.localOpen(id)
  } catch {
    error.value = '本机未授权此文件'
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

onMounted(() => {
  if (route.query.new === '1') beginCreate()
  void load()
})
</script>

<template>
  <main class="h-full overflow-y-auto p-4 text-[var(--text)] sm:p-6">
    <div class="mx-auto max-w-[1000px] space-y-6">
      <header class="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 class="text-2xl font-bold">线上问题记录</h1>
          <p class="text-sm text-[var(--text-muted)]">
            进行中的问题可以暂留空根因；敏感日志请保存在本地笔记。
          </p>
        </div>
        <button
          v-if="!showingForm"
          class="rounded bg-[var(--accent)] px-4 py-2 text-sm text-[var(--accent-contrast)]"
          @click="beginCreate"
        >
          新增问题
        </button>
      </header>

      <p v-if="error" role="alert" class="text-[var(--danger)]">{{ error }}</p>

      <template v-if="!showingForm">
        <div class="flex flex-wrap gap-2">
          <input
            v-model="systemName"
            placeholder="系统"
            aria-label="筛选系统"
            class="min-w-[8rem] flex-1 rounded border p-2 bg-[var(--bg-surface)]"
          />
          <select
            v-model="status"
            aria-label="筛选状态"
            class="rounded border p-2 bg-[var(--bg-surface)]"
          >
            <option value="">全部状态</option>
            <option value="investigating">排查中</option>
            <option value="resolved">已解决</option>
            <option value="review">待复盘</option>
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
          <button class="rounded border px-3 py-2" :disabled="listInFlight" @click="applyFilters">
            筛选
          </button>
        </div>

        <section class="space-y-3">
          <div class="flex flex-wrap items-center justify-between gap-2">
            <h2 class="font-semibold">问题列表</h2>
            <span class="text-xs text-[var(--text-muted)]">{{ pageLabel }}</span>
          </div>

          <p v-if="loading" class="text-sm text-[var(--text-muted)]">加载中…</p>
          <p v-else-if="!rows.length" class="rounded-xl border border-dashed border-[var(--border)] p-6 text-center text-sm text-[var(--text-muted)]">
            暂无问题记录。可点击「新增问题」或由 AI 助手写入。
          </p>

          <article
            v-for="item in rows"
            v-else
            :key="item.id"
            class="rounded-xl border border-[var(--border)] p-4"
          >
            <div class="flex flex-wrap items-center gap-3">
              <h3 class="font-semibold">{{ item.title }}</h3>
              <span class="text-xs text-[var(--text-muted)]"
                >{{ item.status }} · {{ item.systemName || '未分类' }}</span
              >
            </div>
            <p class="mt-1 text-sm">下一步：{{ item.reviewAction || item.resolution || '继续排查' }}</p>
            <p class="text-xs text-[var(--text-muted)]">
              {{ item.occurredAt || '时间未填' }} · 发生 {{ item.occurrenceCount ?? 1 }} 次<span
                v-if="item.lastSeenAt"
              >
                · 最近 {{ item.lastSeenAt }}</span
              >
            </p>
            <div class="mt-2 flex flex-wrap gap-3 text-sm">
              <button @click="edit(item)">编辑</button>
              <button
                v-if="item.taskId && item.projectId"
                @click="router.push(`/p/${item.projectId}/task/${item.taskId}`)"
              >
                关联任务
              </button>
              <button v-if="item.localRef && bridge" @click="openLocal(item.localRef)">本地笔记</button>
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

      <section v-else class="rounded-xl border border-[var(--border)] p-4">
        <div class="mb-3 flex items-center justify-between gap-2">
          <h2 class="font-semibold">{{ formTitle }}</h2>
          <button class="text-sm text-[var(--text-muted)]" @click="returnToList">返回列表</button>
        </div>
        <div class="grid gap-3 md:grid-cols-2">
          <input
            v-model="draft.title"
            placeholder="标题"
            aria-label="标题"
            class="rounded border p-2 bg-[var(--bg-surface)]"
          />
          <input
            v-model="draft.occurredAt"
            type="datetime-local"
            aria-label="发生时间"
            class="rounded border p-2 bg-[var(--bg-surface)]"
          />
          <input
            v-model="draft.systemName"
            placeholder="系统"
            aria-label="系统"
            class="rounded border p-2 bg-[var(--bg-surface)]"
          />
          <input
            v-model="draft.environment"
            placeholder="环境"
            aria-label="环境"
            class="rounded border p-2 bg-[var(--bg-surface)]"
          />
          <textarea v-model="draft.symptom" placeholder="现象" aria-label="现象" class="rounded border p-2 bg-[var(--bg-surface)]" />
          <textarea v-model="draft.impact" placeholder="影响" aria-label="影响" class="rounded border p-2 bg-[var(--bg-surface)]" />
          <textarea v-model="draft.steps" placeholder="排查步骤" aria-label="排查步骤" class="rounded border p-2 bg-[var(--bg-surface)]" />
          <textarea
            v-model="draft.rootCause"
            placeholder="根因（可留空）"
            aria-label="根因"
            class="rounded border p-2 bg-[var(--bg-surface)]"
          />
          <textarea v-model="draft.resolution" placeholder="处理办法" aria-label="处理办法" class="rounded border p-2 bg-[var(--bg-surface)]" />
          <textarea
            v-model="draft.reviewAction"
            placeholder="复盘动作 / 下一步"
            aria-label="复盘动作"
            class="rounded border p-2 bg-[var(--bg-surface)]"
          />
          <select v-model="draft.status" aria-label="状态" class="rounded border p-2 bg-[var(--bg-surface)]">
            <option value="investigating">排查中</option>
            <option value="resolved">已解决</option>
            <option value="review">待复盘</option>
          </select>
          <input
            v-model.number="draft.taskId"
            type="number"
            min="1"
            placeholder="关联任务 ID（可选）"
            aria-label="关联任务 ID"
            class="rounded border p-2 bg-[var(--bg-surface)]"
          />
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
        <div class="mt-3 flex flex-wrap gap-2">
          <button
            class="rounded bg-[var(--accent)] px-4 py-2 text-[var(--accent-contrast)]"
            :disabled="!draft.title.trim()"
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