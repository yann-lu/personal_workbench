<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { format } from 'date-fns'
import { ChevronDown, Plus, Trash2 } from 'lucide-vue-next'
import { createJob, listJobs, removeJob, updateJob } from '@/entities/job/api'
import { STAGE_LABELS, STAGE_ORDER } from '@/entities/job/types'
import type { Job, JobStage, SaveJobRequest } from '@/entities/job/types'
import Button from '@/shared/ui/Button.vue'
import Dialog from '@/shared/ui/Dialog.vue'
import Dropdown from '@/shared/ui/Dropdown.vue'
import type { DropdownItem } from '@/shared/ui/Dropdown.vue'
import EmptyState from '@/shared/ui/EmptyState.vue'
import Input from '@/shared/ui/Input.vue'
import { useToastStore } from '@/shared/ui/toast-store'

const toastStore = useToastStore()

/* ---------- 列表加载 ---------- */

const jobs = ref<Job[]>([])
const ready = ref(false)
const failed = ref(false)

async function load(): Promise<void> {
  failed.value = false
  try {
    jobs.value = await listJobs()
  } catch {
    failed.value = true
  } finally {
    ready.value = true
  }
}

onMounted(() => {
  void load()
})

/** 按 stage 分列（列顺序固定 STAGE_ORDER；列内沿用服务端 updated_at DESC） */
const columns = computed<Record<JobStage, Job[]>>(() => {
  const map = {} as Record<JobStage, Job[]>
  for (const stage of STAGE_ORDER) map[stage] = []
  for (const job of jobs.value) map[job.stage].push(job)
  return map
})

/* ---------- 日期 ---------- */

function todayStr(): string {
  return format(new Date(), 'yyyy-MM-dd')
}

/* ---------- 新增 / 编辑：复用同一表单 ---------- */

interface JobForm {
  company: string
  position: string
  stage: JobStage
  appliedAt: string
  note: string
}

function emptyForm(): JobForm {
  return { company: '', position: '', stage: 'applied', appliedAt: todayStr(), note: '' }
}

const formOpen = ref(false)
const editing = ref<Job | null>(null)
const form = ref<JobForm>(emptyForm())
const saving = ref(false)

function openCreate(): void {
  editing.value = null
  form.value = emptyForm()
  formOpen.value = true
}

function openEdit(job: Job): void {
  editing.value = job
  form.value = {
    company: job.company,
    position: job.position ?? '',
    stage: job.stage,
    appliedAt: job.appliedAt,
    note: job.note ?? '',
  }
  formOpen.value = true
}

function closeForm(): void {
  if (!saving.value) formOpen.value = false
}

/** 阶段下拉：复用 Dropdown（8 选 1） */
const stageMenuOpen = ref(false)
const stageItems: DropdownItem[] = STAGE_ORDER.map((s) => ({ key: s, label: STAGE_LABELS[s] }))

function onStageSelect(key: string): void {
  form.value.stage = key as JobStage
}

/** PUT 全量请求体：可空字段 undefined → 后端透传清空（表单与拖拽复用；空串归一为 undefined） */
function fullReq(job: Pick<Job, 'company' | 'position' | 'stage' | 'appliedAt' | 'note'>): SaveJobRequest {
  return {
    company: typeof job.company === 'string' ? job.company.trim() : job.company,
    position: (typeof job.position === 'string' && job.position.trim()) || undefined,
    stage: job.stage,
    appliedAt: job.appliedAt || todayStr(),
    note: (typeof job.note === 'string' && job.note.trim()) || undefined,
  }
}

async function confirmSave(): Promise<void> {
  const company = form.value.company.trim()
  if (!company || saving.value) return
  saving.value = true
  const req = fullReq({ ...form.value, company })
  try {
    if (editing.value) {
      await updateJob(editing.value.id, req)
      toastStore.success('已保存')
    } else {
      const created = await createJob(req)
      toastStore.success(`已新增「${created.company}」`)
    }
    formOpen.value = false
    await load()
  } catch {
    toastStore.error(editing.value ? '保存失败，请稍后重试' : '新增失败，请稍后重试')
  } finally {
    saving.value = false
  }
}

/* ---------- 删除：确认弹窗 ---------- */

const deleteTarget = ref<Job | null>(null)
const deleting = ref(false)

async function confirmDelete(): Promise<void> {
  const target = deleteTarget.value
  if (!target || deleting.value) return
  deleting.value = true
  try {
    await removeJob(target.id)
    formOpen.value = false
    deleteTarget.value = null
    toastStore.success(`已删除「${target.company}」`)
    await load()
  } catch {
    toastStore.error('删除失败，请稍后重试')
  } finally {
    deleting.value = false
  }
}

/* ---------- 拖拽换阶段：HTML5 原生 draggable（同日历视图模式），乐观更新 + 失败回滚 ---------- */

const draggingId = ref<string | null>(null)
const dragOverStage = ref<JobStage | null>(null)

function onDragStart(job: Job, e: DragEvent): void {
  draggingId.value = job.id
  if (e.dataTransfer) {
    // Firefox 需要 setData 才允许拖动
    e.dataTransfer.setData('text/plain', job.id)
    e.dataTransfer.effectAllowed = 'move'
  }
}

function onDragEnd(): void {
  draggingId.value = null
  dragOverStage.value = null
}

async function onDrop(stage: JobStage, e: DragEvent): Promise<void> {
  const id = draggingId.value ?? e.dataTransfer?.getData('text/plain') ?? null
  draggingId.value = null
  dragOverStage.value = null
  const job = jobs.value.find((j) => j.id === id)
  if (!job || job.stage === stage) return
  const prevStage = job.stage
  job.stage = stage // 乐观更新
  try {
    // 后端 PUT 是全量更新语义：必须携带完整卡片数据，否则可空字段会被清空
    await updateJob(job.id, fullReq(job))
  } catch {
    job.stage = prevStage // 回滚
    toastStore.error('移动失败')
  }
}
</script>

<template>
  <div class="anim-view flex h-full flex-col bg-[var(--bg-app)]">
    <header class="flex shrink-0 items-center justify-between gap-4 px-4 pt-4">
      <div class="flex items-baseline gap-3">
        <h2 class="text-[22px] font-bold tracking-tight text-[var(--text-strong)]">求职</h2>
        <p class="text-[12px] text-[var(--text-muted)]">投递进度看板，拖动卡片切换阶段。</p>
      </div>
      <Button variant="primary" @click="openCreate">
        <template #icon><Plus :size="14" /></template>
        新增投递
      </Button>
    </header>

    <!-- 加载骨架 -->
    <div v-if="!ready" class="min-h-0 flex-1" aria-hidden="true">
      <div class="flex h-full gap-3 overflow-hidden p-3">
        <div
          v-for="i in 8"
          :key="i"
          class="flex w-[272px] shrink-0 flex-col overflow-hidden rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)]"
        >
          <div class="h-9 shrink-0 animate-pulse border-b border-[var(--border)] bg-[var(--bg-subtle)]"></div>
          <div class="space-y-1.5 p-1.5">
            <div v-for="k in 3" :key="k" class="h-12 animate-pulse rounded-[8px] bg-[var(--bg-subtle)]"></div>
          </div>
        </div>
      </div>
    </div>

    <!-- 加载失败 -->
    <div v-else-if="failed" class="min-h-0 flex-1 p-3">
      <EmptyState title="求职数据加载失败" hint="请检查网络后重试。" cta="重试" @action="load()" />
    </div>

    <!-- 空态 -->
    <div v-else-if="jobs.length === 0" class="min-h-0 flex-1 p-3">
      <EmptyState title="还没有投递记录" hint="点右上角新增，拖动卡片更换阶段。" />
    </div>

    <!-- 看板：8 列横向滚动 -->
    <div v-else class="min-h-0 flex-1 overflow-x-auto">
      <div class="flex h-full gap-3 p-3">
        <section
          v-for="stage in STAGE_ORDER"
          :key="stage"
          class="flex w-[272px] shrink-0 flex-col overflow-hidden rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)]"
          :class="dragOverStage === stage ? 'ring-2 ring-[var(--accent)]' : ''"
          @dragover.prevent="dragOverStage = stage"
          @drop.prevent="onDrop(stage, $event)"
        >
          <div class="flex h-9 shrink-0 items-center gap-2 border-b border-[var(--border)] px-3">
            <h3 class="flex-1 truncate text-[13px] font-semibold text-[var(--text-strong)]">{{ STAGE_LABELS[stage] }}</h3>
            <span class="text-[12px] tabular-nums text-[var(--text-muted)]">{{ columns[stage].length }}</span>
          </div>
          <div class="min-h-0 flex-1 space-y-1.5 overflow-y-auto px-1.5 py-1.5">
            <button
              v-for="job in columns[stage]"
              :key="job.id"
              class="w-full cursor-grab select-none rounded-[8px] bg-[var(--bg-subtle)] p-2 text-left transition-colors hover:bg-[var(--bg-selected)]"
              :class="draggingId === job.id ? 'opacity-25' : ''"
              draggable="true"
              @dragstart="onDragStart(job, $event)"
              @dragend="onDragEnd"
              @click="openEdit(job)"
            >
              <p class="truncate text-[13px] leading-snug text-[var(--text-strong)]">{{ job.company }}</p>
              <p v-if="job.position" class="mt-0.5 truncate text-[12px] text-[var(--text-muted)]">{{ job.position }}</p>
              <p class="mt-1 text-[11px] tabular-nums text-[var(--text-faint)]">{{ job.appliedAt }}</p>
            </button>
            <div
              v-if="draggingId && dragOverStage === stage"
              class="h-12 shrink-0 rounded-[8px] border-2 border-dashed border-[var(--accent)] bg-[var(--accent-soft)]"
            />
            <p
              v-if="columns[stage].length === 0 && !(draggingId && dragOverStage === stage)"
              class="py-6 text-center text-[12px] text-[var(--text-faint)]"
            >
              拖卡片到这里
            </p>
          </div>
        </section>
      </div>
    </div>
  </div>

  <!-- 新增 / 编辑投递 -->
  <Dialog :open="formOpen" :title="editing ? '编辑投递' : '新增投递'" :width="480" @close="closeForm">
    <div class="space-y-3.5">
      <div>
        <label class="mb-1.5 block text-[12px] font-semibold text-[var(--text-muted)]">公司</label>
        <Input v-model="form.company" placeholder="公司名称" @keydown.enter="confirmSave" />
      </div>
      <div>
        <label class="mb-1.5 block text-[12px] font-semibold text-[var(--text-muted)]">岗位</label>
        <Input v-model="form.position" placeholder="如 后端开发工程师（可选）" />
      </div>
      <div class="grid grid-cols-2 gap-3">
        <div>
          <label class="mb-1.5 block text-[12px] font-semibold text-[var(--text-muted)]">阶段</label>
          <Dropdown
            :open="stageMenuOpen"
            :items="stageItems"
            placement="bottom-start"
            @close="stageMenuOpen = false"
            @select="onStageSelect"
          >
            <template #trigger>
              <button
                type="button"
                class="flex h-9 w-full items-center justify-between rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)] px-3 text-[13px] transition-colors duration-[var(--dur-micro)] hover:border-[var(--border-strong)]"
                @click="stageMenuOpen = !stageMenuOpen"
              >
                <span>{{ STAGE_LABELS[form.stage] }}</span>
                <ChevronDown :size="14" class="shrink-0 text-[var(--text-faint)]" />
              </button>
            </template>
          </Dropdown>
        </div>
        <div>
          <label class="mb-1.5 block text-[12px] font-semibold text-[var(--text-muted)]">投递日期</label>
          <Input v-model="form.appliedAt" type="date" />
        </div>
      </div>
      <div>
        <label class="mb-1.5 block text-[12px] font-semibold text-[var(--text-muted)]">备注</label>
        <textarea
          v-model="form.note"
          rows="3"
          placeholder="面经要点、最近进展…"
          class="w-full resize-none rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)] px-3 py-2 text-[13px] leading-relaxed transition-colors duration-[var(--dur-micro)] placeholder:text-[var(--text-faint)] hover:border-[var(--border-strong)] focus:border-[var(--accent)] focus:shadow-[0_0_0_3px_var(--accent-soft)] focus:outline-none"
        ></textarea>
      </div>
    </div>
    <template #footer>
      <div class="flex w-full items-center justify-between">
        <button
          v-if="editing"
          class="inline-flex h-9 items-center gap-1.5 rounded-[8px] px-3 text-[13px] font-semibold text-[var(--danger)] transition-colors duration-[var(--dur-micro)] hover:bg-[var(--danger)]/10 disabled:pointer-events-none disabled:opacity-45"
          :disabled="saving"
          @click="deleteTarget = editing"
        >
          <Trash2 :size="14" />
          删除
        </button>
        <span v-else></span>
        <div class="flex gap-2">
          <Button @click="closeForm">取消</Button>
          <Button variant="primary" :loading="saving" :disabled="!form.company.trim()" @click="confirmSave">
            {{ editing ? '保存' : '新增' }}
          </Button>
        </div>
      </div>
    </template>
  </Dialog>

  <!-- 删除确认 -->
  <Dialog :open="deleteTarget !== null" title="删除投递" @close="deleteTarget = null">
    <p class="text-[13px] text-[var(--text-muted)]">
      确定删除「{{ deleteTarget?.company }}」的投递记录？此操作不可撤销。
    </p>
    <template #footer>
      <Button @click="deleteTarget = null">取消</Button>
      <Button variant="danger" :loading="deleting" @click="confirmDelete">删除</Button>
    </template>
  </Dialog>
</template>
