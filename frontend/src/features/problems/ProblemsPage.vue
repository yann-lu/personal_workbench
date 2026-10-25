<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { format, parseISO } from 'date-fns'
import { Plus, Trash2 } from 'lucide-vue-next'
import {
  createProblem,
  fetchProblemStats,
  listProblems,
  removeProblem,
  reviewProblem,
  updateProblem,
} from '@/entities/problem/api'
import type { Problem, ProblemDifficulty, ProblemStats, SaveProblemRequest } from '@/entities/problem/types'
import Button from '@/shared/ui/Button.vue'
import Dialog from '@/shared/ui/Dialog.vue'
import EmptyState from '@/shared/ui/EmptyState.vue'
import Input from '@/shared/ui/Input.vue'
import { useToastStore } from '@/shared/ui/toast-store'

const toastStore = useToastStore()

/* ---------- 列表 + 统计加载 ---------- */

const reviewProblems = ref<Problem[]>([])
const allProblems = ref<Problem[]>([])
const stats = ref<ProblemStats | null>(null)
const ready = ref(false)
const failed = ref(false)

async function load(): Promise<void> {
  failed.value = false
  try {
    const [review, all, stat] = await Promise.all([
      listProblems('review'),
      listProblems('all'),
      fetchProblemStats(),
    ])
    reviewProblems.value = review
    allProblems.value = all
    stats.value = stat
  } catch {
    failed.value = true
  } finally {
    ready.value = true
  }
}

onMounted(() => {
  void load()
})

/* ---------- 难度展示（easy=success / medium=warning / hard=danger） ---------- */

const DIFFICULTY_META: Record<ProblemDifficulty, { label: string; color: string }> = {
  easy: { label: '简单', color: 'var(--success)' },
  medium: { label: '中等', color: 'var(--warning)' },
  hard: { label: '困难', color: 'var(--danger)' },
}

function difficultyBadgeStyle(meta: { color: string }): Record<string, string> {
  return { color: meta.color, background: `color-mix(in srgb, ${meta.color} 13%, transparent)` }
}

/* ---------- 日期格式化 ---------- */

function todayStr(): string {
  return format(new Date(), 'yyyy-MM-dd')
}

/** 今年显示 M月d日，往年带年份 */
function formatSolvedDate(dateStr: string): string {
  const d = parseISO(dateStr)
  const sameYear = d.getFullYear() === new Date().getFullYear()
  return sameYear ? format(d, 'M月d日') : format(d, 'yyyy年M月d日')
}

/* ---------- 记一题 / 编辑：复用同一表单 ---------- */

interface ProblemForm {
  title: string
  platform: string
  url: string
  difficulty: ProblemDifficulty | null
  /** 原始输入串，保存时按顿号/中英文逗号拆分归一 */
  tags: string
  note: string
  solvedAt: string
  /** 编辑回填：原排期日期（null = 不在队列） */
  nextReviewAt: string | null
  inQueue: boolean
}

function emptyForm(): ProblemForm {
  return {
    title: '',
    platform: '',
    url: '',
    difficulty: null,
    tags: '',
    note: '',
    solvedAt: todayStr(),
    nextReviewAt: null,
    inQueue: false,
  }
}

const formOpen = ref(false)
const editing = ref<Problem | null>(null)
const form = ref<ProblemForm>(emptyForm())
const saving = ref(false)

function openCreate(): void {
  editing.value = null
  form.value = emptyForm()
  formOpen.value = true
}

function openEdit(problem: Problem): void {
  editing.value = problem
  form.value = {
    title: problem.title,
    platform: problem.platform ?? '',
    url: problem.url ?? '',
    difficulty: problem.difficulty,
    tags: problem.tags.join(', '),
    note: problem.note ?? '',
    solvedAt: problem.solvedAt,
    nextReviewAt: problem.nextReviewAt,
    inQueue: problem.nextReviewAt !== null,
  }
  formOpen.value = true
}

function closeForm(): void {
  if (!saving.value) formOpen.value = false
}

const difficultyOptions = Object.entries(DIFFICULTY_META) as [ProblemDifficulty, { label: string; color: string }][]

function toggleDifficulty(d: ProblemDifficulty): void {
  form.value.difficulty = form.value.difficulty === d ? null : d
}

/** 标签归一：按中英文逗号、顿号拆分，去空 */
function normalizeTags(raw: string): string[] {
  return raw
    .split(/[,，、]/)
    .map((t) => t.trim())
    .filter(Boolean)
}

async function confirmSave(): Promise<void> {
  const title = form.value.title.trim()
  const target = editing.value
  if (!title || saving.value) return
  saving.value = true
  const tags = normalizeTags(form.value.tags)
  const req: SaveProblemRequest = {
    title,
    platform: form.value.platform.trim() || undefined,
    url: form.value.url.trim() || undefined,
    difficulty: form.value.difficulty ?? undefined,
    tags: tags.length > 0 ? tags : undefined,
    note: form.value.note.trim() || undefined,
    solvedAt: form.value.solvedAt || todayStr(),
    // 勾选队列：新建或原本无排期 → 从今天起算；已有排期则保留原日期
    nextReviewAt: form.value.inQueue ? (form.value.nextReviewAt ?? todayStr()) : undefined,
  }
  try {
    if (target) {
      await updateProblem(target.id, req)
      toastStore.success('已保存')
    } else {
      const created = await createProblem(req)
      toastStore.success(`已记录「${created.title}」`)
    }
    formOpen.value = false
    // 队列归属与排序由服务端决定，统一全量刷新列表与统计
    await load()
  } catch {
    toastStore.error(target ? '保存失败，请稍后重试' : '记录失败，请稍后重试')
  } finally {
    saving.value = false
  }
}

/* ---------- 复盘一次：顺延队列 + 全量刷新 ---------- */

const reviewing = ref(new Set<string>())

async function onReview(problem: Problem): Promise<void> {
  if (reviewing.value.has(problem.id)) return
  reviewing.value.add(problem.id)
  try {
    const res = await reviewProblem(problem.id)
    toastStore.success(`已排期到 ${format(parseISO(res.nextReviewAt), 'M月d日')}`)
    await load()
  } catch {
    toastStore.error('复盘失败，请稍后重试')
  } finally {
    reviewing.value.delete(problem.id)
  }
}

/* ---------- 删除：确认弹窗 ---------- */

const deleteTarget = ref<Problem | null>(null)
const deleting = ref(false)

async function confirmDelete(): Promise<void> {
  const target = deleteTarget.value
  if (!target || deleting.value) return
  deleting.value = true
  try {
    await removeProblem(target.id)
    deleteTarget.value = null
    toastStore.success(`已删除「${target.title}」`)
    await load()
  } catch {
    toastStore.error('删除失败，请稍后重试')
  } finally {
    deleting.value = false
  }
}

/* ---------- 行视图：预解出难度 meta，避免模板内判空 ---------- */

const queueRows = computed(() =>
  reviewProblems.value.map((p) => ({
    problem: p,
    difficulty: p.difficulty ? DIFFICULTY_META[p.difficulty] : null,
  })),
)

const allRows = computed(() =>
  allProblems.value.map((p) => ({
    problem: p,
    difficulty: p.difficulty ? DIFFICULTY_META[p.difficulty] : null,
    solvedLabel: formatSolvedDate(p.solvedAt),
  })),
)
</script>

<template>
  <div class="h-full overflow-y-auto">
    <div class="w-full max-w-[880px] px-8 pt-10 pb-10 anim-view">
      <header class="mb-6 flex items-start justify-between gap-4">
        <div>
          <h2 class="text-[22px] font-bold tracking-tight text-[var(--text-strong)]">刷题</h2>
          <p class="mt-1 text-[13px] text-[var(--text-muted)]">记下每一题，错题按遗忘曲线重刷。</p>
        </div>
        <Button variant="primary" @click="openCreate">
          <template #icon><Plus :size="14" /></template>
          记一题
        </Button>
      </header>

      <!-- 加载骨架 -->
      <div v-if="!ready" class="space-y-3" aria-hidden="true">
        <div class="h-[72px] animate-pulse rounded-[8px] bg-[var(--bg-subtle)]"></div>
        <div class="overflow-hidden rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)]">
          <div
            v-for="i in 4"
            :key="i"
            class="h-12 animate-pulse border-b border-[var(--border)] bg-[var(--bg-subtle)] last:border-b-0"
          ></div>
        </div>
      </div>

      <!-- 加载失败 -->
      <div v-else-if="failed">
        <EmptyState title="刷题数据加载失败" hint="请检查网络后重试。" cta="重试" @action="load()" />
      </div>

      <div v-else-if="allProblems.length === 0">
        <EmptyState title="还没有题目" hint="点右上角记一题。" />
      </div>

      <template v-else>
        <!-- 统计行（样式照首页今日专注卡） -->
        <section class="rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)] px-5 py-4">
          <div class="flex items-center gap-6">
            <div>
              <p class="text-[11px] text-[var(--text-muted)]">累计</p>
              <p class="mt-0.5 text-[16px] font-semibold tabular-nums text-[var(--text-strong)]">
                {{ stats ? `${stats.total} 题` : '—' }}
              </p>
            </div>
            <div class="h-8 w-px bg-[var(--border)]" aria-hidden="true"></div>
            <div>
              <p class="text-[11px] text-[var(--text-muted)]">本周</p>
              <p class="mt-0.5 text-[16px] font-semibold tabular-nums text-[var(--text-strong)]">
                {{ stats ? `+${stats.weekCount}` : '—' }}
              </p>
            </div>
            <div class="h-8 w-px bg-[var(--border)]" aria-hidden="true"></div>
            <div>
              <p class="text-[11px] text-[var(--text-muted)]">待重刷</p>
              <p class="mt-0.5 text-[16px] font-semibold tabular-nums text-[var(--text-strong)]">
                {{ stats ? `${stats.dueCount} 题` : '—' }}
              </p>
            </div>
          </div>
        </section>

        <!-- 重刷队列 -->
        <section class="mt-3 overflow-hidden rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)]">
          <h3 class="px-4 pt-4 text-[14px] font-semibold text-[var(--text-strong)]">重刷队列</h3>
          <div v-if="queueRows.length > 0" class="mt-2">
            <div
              v-for="row in queueRows"
              :key="row.problem.id"
              class="flex h-12 items-center gap-3 border-t border-[var(--border)] px-4 transition-colors hover:bg-[var(--bg-hover)]"
            >
              <div class="min-w-0 flex-1">
                <h4 class="truncate text-[13px] font-semibold text-[var(--text-strong)]">{{ row.problem.title }}</h4>
                <p
                  v-if="row.problem.platform || row.difficulty"
                  class="mt-0.5 flex items-center gap-1.5 truncate text-[12px] text-[var(--text-muted)]"
                >
                  <span v-if="row.problem.platform">{{ row.problem.platform }}</span>
                  <span v-if="row.problem.platform && row.difficulty" class="text-[var(--text-faint)]">·</span>
                  <span
                    v-if="row.difficulty"
                    class="inline-flex h-[18px] items-center rounded-[5px] px-1 text-[11px] font-semibold leading-none"
                    :style="difficultyBadgeStyle(row.difficulty)"
                  >{{ row.difficulty.label }}</span>
                </p>
              </div>
              <Button size="sm" :loading="reviewing.has(row.problem.id)" @click="onReview(row.problem)">
                复盘一次
              </Button>
            </div>
          </div>
          <p v-else class="mt-2 border-t border-[var(--border)] px-4 py-3 text-[12px] text-[var(--text-faint)]">
            今天没有要重刷的题目
          </p>
        </section>

        <!-- 全部题目 -->
        <section class="mt-3 overflow-hidden rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)]">
          <div class="flex h-11 items-center justify-between px-4">
            <h3 class="text-[14px] font-semibold text-[var(--text-strong)]">全部题目</h3>
            <span class="text-[12px] tabular-nums text-[var(--text-faint)]">{{ allProblems.length }} 题</span>
          </div>
          <div>
            <div
              v-for="row in allRows"
              :key="row.problem.id"
              class="group border-t border-[var(--border)] px-4 py-2.5 transition-colors hover:bg-[var(--bg-hover)]"
            >
              <div class="flex items-center gap-2.5">
                <button
                  class="min-w-0 flex-1 truncate text-left text-[13px] font-semibold text-[var(--text-strong)]"
                  title="点击编辑"
                  @click="openEdit(row.problem)"
                >
                  {{ row.problem.title }}
                </button>
                <span class="shrink-0 text-[12px] tabular-nums text-[var(--text-muted)]">
                  复盘 {{ row.problem.reviewCount }} 次
                </span>
                <span class="shrink-0 text-[12px] tabular-nums text-[var(--text-faint)]">{{ row.solvedLabel }}</span>
                <button
                  class="shrink-0 rounded-[8px] p-1.5 text-[var(--text-muted)] opacity-0 transition-opacity hover:bg-[var(--bg-hover)] hover:text-[var(--danger)] focus-visible:opacity-100 group-hover:opacity-100"
                  aria-label="删除题目"
                  @click="deleteTarget = row.problem"
                >
                  <Trash2 :size="13" />
                </button>
              </div>
              <div v-if="row.difficulty || row.problem.tags.length > 0" class="mt-1.5 flex flex-wrap items-center gap-1.5">
                <span
                  v-if="row.difficulty"
                  class="inline-flex h-[20px] items-center rounded-[5px] px-1.5 text-[12px] font-semibold leading-none"
                  :style="difficultyBadgeStyle(row.difficulty)"
                >
                  {{ row.difficulty.label }}
                </span>
                <span
                  v-for="tag in row.problem.tags"
                  :key="tag"
                  class="rounded-[5px] bg-[var(--bg-subtle)] px-1.5 py-0.5 text-[11px] leading-[16px] text-[var(--text-muted)]"
                >
                  {{ tag }}
                </span>
              </div>
            </div>
          </div>
        </section>
      </template>
    </div>
  </div>

  <!-- 记一题 / 编辑题目 -->
  <Dialog :open="formOpen" :title="editing ? '编辑题目' : '记一题'" :width="480" @close="closeForm">
    <div class="space-y-3.5">
      <div>
        <label class="mb-1.5 block text-[12px] font-semibold text-[var(--text-muted)]">标题</label>
        <Input v-model="form.title" placeholder="题目标题，如 两数之和" @keydown.enter="confirmSave" />
      </div>
      <div class="grid grid-cols-2 gap-3">
        <div>
          <label class="mb-1.5 block text-[12px] font-semibold text-[var(--text-muted)]">平台</label>
          <Input v-model="form.platform" placeholder="力扣 / 牛客…" />
        </div>
        <div>
          <label class="mb-1.5 block text-[12px] font-semibold text-[var(--text-muted)]">难度</label>
          <div class="inline-flex h-9 w-full items-center rounded-[8px] border border-[var(--border)] bg-[var(--bg-subtle)] p-1">
            <button
              v-for="opt in difficultyOptions"
              :key="opt[0]"
              type="button"
              class="h-7 flex-1 rounded-[8px] text-[12px] transition-colors duration-[var(--dur-micro)]"
              :class="
                form.difficulty === opt[0]
                  ? 'bg-[var(--bg-selected)] font-semibold text-[var(--text-strong)]'
                  : 'text-[var(--text-muted)] hover:text-[var(--text)]'
              "
              @click="toggleDifficulty(opt[0])"
            >
              {{ opt[1].label }}
            </button>
          </div>
        </div>
      </div>
      <div>
        <label class="mb-1.5 block text-[12px] font-semibold text-[var(--text-muted)]">链接</label>
        <Input v-model="form.url" placeholder="题目链接（可选）" />
      </div>
      <div>
        <label class="mb-1.5 block text-[12px] font-semibold text-[var(--text-muted)]">标签</label>
        <Input v-model="form.tags" placeholder="标签，逗号或顿号分隔（可选）" />
      </div>
      <div>
        <label class="mb-1.5 block text-[12px] font-semibold text-[var(--text-muted)]">一句话复盘</label>
        <textarea
          v-model="form.note"
          rows="2"
          placeholder="这题的关键思路 / 踩的坑（可选）"
          class="w-full resize-none rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)] px-3 py-2 text-[13px] leading-relaxed transition-colors duration-[var(--dur-micro)] placeholder:text-[var(--text-faint)] hover:border-[var(--border-strong)] focus:border-[var(--accent)] focus:shadow-[0_0_0_3px_var(--accent-soft)] focus:outline-none"
        ></textarea>
      </div>
      <div class="flex items-end gap-4">
        <div class="flex-1">
          <label class="mb-1.5 block text-[12px] font-semibold text-[var(--text-muted)]">刷题日期</label>
          <Input v-model="form.solvedAt" type="date" />
        </div>
        <label class="flex cursor-pointer select-none items-center gap-2 pb-2.5 text-[13px] text-[var(--text)]">
          <input v-model="form.inQueue" type="checkbox" class="h-4 w-4 accent-[var(--accent)]" />
          加入重刷队列
        </label>
      </div>
    </div>
    <template #footer>
      <Button @click="closeForm">取消</Button>
      <Button variant="primary" :loading="saving" :disabled="!form.title.trim()" @click="confirmSave">
        {{ editing ? '保存' : '记录' }}
      </Button>
    </template>
  </Dialog>

  <!-- 删除确认 -->
  <Dialog :open="deleteTarget !== null" title="删除题目" @close="deleteTarget = null">
    <p class="text-[13px] text-[var(--text-muted)]">
      确定删除「{{ deleteTarget?.title }}」？此操作不可撤销。
    </p>
    <template #footer>
      <Button @click="deleteTarget = null">取消</Button>
      <Button variant="danger" :loading="deleting" @click="confirmDelete">删除</Button>
    </template>
  </Dialog>
</template>
