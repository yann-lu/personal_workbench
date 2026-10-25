<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { format } from 'date-fns'
import { ChevronDown, Dices, Folder, Pencil, Plus, Trash2, X } from 'lucide-vue-next'
import {
  createWheel,
  getWheelDetail,
  listWheels,
  removeWheel,
  renameWheel,
  setWheelItems,
  spinWheel,
} from '@/entities/wheel/api'
import type { Wheel, WheelDetail, WheelItem, WheelRecord } from '@/entities/wheel/types'
import { useFieldStore } from '@/entities/field/store'
import { useProjectStore } from '@/entities/project/store'
import { useTaskStore } from '@/entities/task/store'
import Button from '@/shared/ui/Button.vue'
import Dialog from '@/shared/ui/Dialog.vue'
import Dropdown, { type DropdownItem } from '@/shared/ui/Dropdown.vue'
import EmptyState from '@/shared/ui/EmptyState.vue'
import Input from '@/shared/ui/Input.vue'
import Popover from '@/shared/ui/Popover.vue'
import { useToastStore } from '@/shared/ui/toast-store'

const toastStore = useToastStore()
const projectStore = useProjectStore()
const taskStore = useTaskStore()
const fieldStore = useFieldStore()

/* ---------- 数据加载 ---------- */

const ready = ref(false)
const failed = ref(false)
const wheels = ref<Wheel[]>([])
const currentId = ref<string | null>(null)
const detail = ref<WheelDetail | null>(null)

const currentName = computed(() => detail.value?.name ?? '转盘')
const items = computed<WheelItem[]>(() => detail.value?.items ?? [])
const records = computed<WheelRecord[]>(() => detail.value?.records ?? [])

async function load(): Promise<void> {
  failed.value = false
  try {
    wheels.value = await listWheels()
    if (!currentId.value || !wheels.value.some((w) => w.id === currentId.value)) {
      currentId.value = wheels.value[0]?.id ?? null
    }
    detail.value = currentId.value ? await getWheelDetail(currentId.value) : null
  } catch {
    failed.value = true
  } finally {
    ready.value = true
  }
}

onMounted(() => {
  void load()
  // 任务选择器的数据面：所有未归档项目的字段（识别已完成态）与任务
  void projectStore
    .load()
    .then(() =>
      Promise.all(
        projectStore.active.map((p) =>
          Promise.all([fieldStore.loadFor(p.id), taskStore.loadFor(p.id)]).catch(() => {}),
        ),
      ),
    )
    .catch(() => {})
})

const switching = ref(false)

async function selectWheel(id: string): Promise<void> {
  if (switching.value || id === currentId.value || spinning.value) return
  switching.value = true
  switcherOpen.value = false
  try {
    currentId.value = id
    detail.value = await getWheelDetail(id)
  } catch {
    toastStore.error('加载转盘失败')
  } finally {
    switching.value = false
  }
}

/* ---------- 转盘切换 / 新建 / 重命名 / 删除 ---------- */

const switcherOpen = ref(false)

const createOpen = ref(false)
const createName = ref('')
const creating = ref(false)

function openCreate(): void {
  createName.value = ''
  createOpen.value = true
}

async function confirmCreate(): Promise<void> {
  const name = createName.value.trim()
  if (!name || creating.value) return
  creating.value = true
  try {
    const wheel = await createWheel(name)
    wheels.value = [...wheels.value, wheel]
    createOpen.value = false
    currentId.value = wheel.id
    detail.value = { id: wheel.id, name: wheel.name, items: [], records: [] }
    toastStore.success(`已创建「${wheel.name}」`)
  } catch {
    toastStore.error('创建失败，请稍后重试')
  } finally {
    creating.value = false
  }
}

const renameOpen = ref(false)
const renameValue = ref('')
const renaming = ref(false)

function openRename(): void {
  if (!detail.value) return
  renameValue.value = detail.value.name
  renameOpen.value = true
}

async function confirmRename(): Promise<void> {
  const name = renameValue.value.trim()
  if (!name || !currentId.value || renaming.value) return
  renaming.value = true
  try {
    await renameWheel(currentId.value, name)
    if (detail.value) detail.value.name = name
    const wheel = wheels.value.find((w) => w.id === currentId.value)
    if (wheel) wheel.name = name
    renameOpen.value = false
    toastStore.success('已重命名')
  } catch {
    toastStore.error('重命名失败，请稍后重试')
  } finally {
    renaming.value = false
  }
}

const deleteOpen = ref(false)
const deleting = ref(false)

async function confirmDelete(): Promise<void> {
  if (!currentId.value || deleting.value) return
  deleting.value = true
  try {
    await removeWheel(currentId.value)
    wheels.value = wheels.value.filter((w) => w.id !== currentId.value)
    const next = wheels.value[0]?.id ?? null
    currentId.value = next
    detail.value = next ? await getWheelDetail(next) : null
    deleteOpen.value = false
    toastStore.success('转盘已删除')
  } catch {
    toastStore.error('删除失败，请稍后重试')
  } finally {
    deleting.value = false
  }
}

/* ---------- 参与任务：项目筛选 + 搜索添加 / 移除（全量替换，乐观更新 + 失败回滚） ---------- */

const pickerOpen = ref(false)
const pickerQuery = ref('')
const pickerProjectId = ref<string>('all')
const projectDropOpen = ref(false)
const busyItems = ref(false)

interface PickableTask {
  id: string
  title: string
  /** 选择列表里的展示文案（子任务带 └ 层级标记），不写入转盘 */
  displayTitle: string
  projectId: string
  projectName: string
}

// 未完成任务均可上转盘，子任务用 └ 前缀标识层级
const allTasks = computed<PickableTask[]>(() =>
  projectStore.active.flatMap((p) => {
    const statusField = fieldStore
      .fields(p.id)
      .find((f) => f.isBuiltin && f.name === 'status')
    const doneOptionId = statusField?.options.find((o) => o.role === 'done')?.id
    return taskStore
      .tasks(p.id)
      .filter((t) => !statusField || !doneOptionId || t.values[statusField.id] !== doneOptionId)
      .map((t) => ({
        id: t.id,
        title: t.title,
        displayTitle: t.parentId ? `└ ${t.title}` : t.title,
        projectId: p.id,
        projectName: p.name,
      }))
  }),
)

const pickedIds = computed(() => new Set(items.value.map((i) => i.taskId)))

// 所选项目被归档/删除后自动回落为「全部」
const pickerProject = computed(() =>
  pickerProjectId.value === 'all'
    ? null
    : (projectStore.active.find((p) => p.id === pickerProjectId.value) ?? null),
)

const pickerProjectLabel = computed(() => pickerProject.value?.name ?? '全部项目')

const pickerTasks = computed(() => {
  const q = pickerQuery.value.trim().toLowerCase()
  return allTasks.value
    .filter((t) => !pickerProject.value || t.projectId === pickerProject.value.id)
    .filter((t) => !pickedIds.value.has(t.id))
    .filter((t) => !q || t.title.toLowerCase().includes(q))
    .slice(0, 80)
})

/** 各项目还可加入的任务数（已在转盘里的不计），展示在下拉选项里 */
const selectableCount = computed(() => {
  const map = new Map<string, number>()
  for (const t of allTasks.value) {
    if (pickedIds.value.has(t.id)) continue
    map.set(t.projectId, (map.get(t.projectId) ?? 0) + 1)
  }
  return map
})

const selectableTotal = computed(() => {
  let n = 0
  for (const count of selectableCount.value.values()) n += count
  return n
})

const projectOptions = computed<DropdownItem[]>(() => [
  { key: 'all', label: `全部项目（${selectableTotal.value}）` },
  ...projectStore.active.map((p) => ({
    key: p.id,
    label: `${p.name}（${selectableCount.value.get(p.id) ?? 0}）`,
  })),
])

const pickerEmptyHint = computed(() => {
  if (!allTasks.value.length) return '暂无任务，先到项目中创建'
  if (pickerProject.value) return '该项目没有可加入的任务'
  return '没有匹配的任务'
})

async function commitItems(next: WheelItem[]): Promise<void> {
  if (!detail.value || !currentId.value || busyItems.value || spinning.value) return
  const previous = detail.value.items
  detail.value.items = next
  busyItems.value = true
  try {
    detail.value.items = await setWheelItems(
      currentId.value,
      next.map((i) => i.taskId),
    )
    const wheel = wheels.value.find((w) => w.id === currentId.value)
    if (wheel) wheel.itemCount = detail.value.items.length
  } catch {
    detail.value.items = previous
    toastStore.error('保存失败，请稍后重试')
  } finally {
    busyItems.value = false
  }
}

function addTask(task: PickableTask): void {
  if (items.value.some((i) => i.taskId === task.id)) return
  pickerOpen.value = false
  pickerQuery.value = ''
  void commitItems([...items.value, { id: `tmp-${task.id}`, taskId: task.id, title: task.title }])
}

function removeItem(item: WheelItem): void {
  void commitItems(items.value.filter((i) => i.taskId !== item.taskId))
}

/* ---------- 转盘绘制与转动 ---------- */

// 扇区从 12 点方向起顺时针排布；结果由服务端随机给出，这里只负责把动画转到对应扇区
const R_OUT = 98
const R_IN = 46
const SPIN_TURNS = 5
const SPIN_MS = 4200

const SEG_COLORS = ['green', 'blue', 'amber', 'purple', 'teal', 'red', 'gray', 'orange']

const segmentCount = computed(() => Math.max(items.value.length, 1))

function segColor(index: number): string {
  // 8 色循环；仅 1 个任务余数时首尾相接会撞色，末扇区换邻色
  let c = index % SEG_COLORS.length
  if (items.value.length > 1 && items.value.length % SEG_COLORS.length === 1 && index === items.value.length - 1) {
    c = 1
  }
  return `var(--tag-${SEG_COLORS[c]}-dot)`
}

function polar(angleDeg: number, radius: number): [number, number] {
  const rad = (angleDeg * Math.PI) / 180
  return [100 + radius * Math.sin(rad), 100 - radius * Math.cos(rad)]
}

function segPath(index: number): string {
  const seg = 360 / segmentCount.value
  const a0 = index * seg
  const a1 = (index + 1) * seg
  const large = a1 - a0 > 180 ? 1 : 0
  const [x0, y0] = polar(a0, R_OUT)
  const [x1, y1] = polar(a1, R_OUT)
  const [x2, y2] = polar(a1, R_IN)
  const [x3, y3] = polar(a0, R_IN)
  return `M ${x0} ${y0} A ${R_OUT} ${R_OUT} 0 ${large} 1 ${x1} ${y1} L ${x2} ${y2} A ${R_IN} ${R_IN} 0 ${large} 0 ${x3} ${y3} Z`
}

/** 单任务时转盘画整环（360° 扇区路径退化，用粗描边圆环代替） */
const singleRing = computed(() => items.value.length === 1)

function labelRotate(index: number): string {
  const seg = 360 / segmentCount.value
  const mid = index * seg + seg / 2
  // 下半圈文字加 180° 翻转，保证始终正向可读
  const flip = mid > 90 && mid < 270 ? ' rotate(180 100 27)' : ''
  return `rotate(${mid} 100 100)${flip}`
}

function labelText(title: string): string {
  const n = items.value.length
  const max = n <= 8 ? 9 : n <= 12 ? 7 : n <= 20 ? 5 : 4
  return title.length > max ? `${title.slice(0, max)}…` : title
}

function labelSize(): number {
  const n = items.value.length
  return n <= 8 ? 8 : n <= 12 ? 7.5 : n <= 20 ? 6.5 : 6
}

const rotation = ref(0)
const spinning = ref(false)
const lastResult = ref<WheelRecord | null>(null)
const wheelStyle = computed(() => ({
  transform: `rotate(${rotation.value}deg)`,
  transition: spinning.value ? `transform ${SPIN_MS}ms cubic-bezier(0.15, 0.72, 0.22, 1)` : 'none',
}))

async function onSpin(): Promise<void> {
  if (spinning.value || !currentId.value || items.value.length === 0) return
  spinning.value = true
  lastResult.value = null
  let record: WheelRecord
  try {
    record = await spinWheel(currentId.value)
  } catch {
    spinning.value = false
    return
  }
  // 服务端已定结果：按抽中任务所在扇区把指针（12 点方向）转过去
  const seg = 360 / segmentCount.value
  const idx = items.value.findIndex((i) => i.taskId === record.taskId)
  const center = (((idx >= 0 ? idx : 0) * seg + seg / 2) % 360 + 360) % 360
  const targetMod = (360 - center) % 360
  const currentMod = ((rotation.value % 360) + 360) % 360
  const delta = (targetMod - currentMod + 360) % 360
  rotation.value += SPIN_TURNS * 360 + delta
  window.setTimeout(() => {
    spinning.value = false
    lastResult.value = record
    if (detail.value) {
      detail.value.records = [record, ...detail.value.records].slice(0, 50)
    }
    const wheel = wheels.value.find((w) => w.id === currentId.value)
    if (wheel) {
      wheel.lastSpinAt = record.createdAt
      wheel.lastSpinTitle = record.taskTitle
    }
  }, SPIN_MS + 60)
}

/* ---------- 记录时间 ---------- */

function recordTime(iso: string): string {
  const date = new Date(iso)
  return Number.isNaN(date.getTime()) ? iso : format(date, 'MM-dd HH:mm')
}
</script>

<template>
  <div class="anim-view flex h-full flex-col bg-[var(--bg-app)]">
    <header class="flex shrink-0 flex-wrap items-center justify-between gap-3 px-4 pt-4">
      <div class="flex items-baseline gap-3">
        <h2 class="text-[22px] font-bold tracking-tight text-[var(--text-strong)]">转盘</h2>
        <p class="text-[12px] text-[var(--text-muted)]">挑几个任务上转盘，转一圈定一个。</p>
      </div>
      <div class="flex items-center gap-2">
        <Popover
          v-if="wheels.length"
          :open="switcherOpen"
          placement="bottom-end"
          :width="260"
          @close="switcherOpen = false"
        >
          <template #trigger>
            <button
              class="inline-flex h-8 max-w-[220px] items-center gap-1.5 rounded-[8px] border border-[var(--control-border)] bg-[var(--bg-surface)] px-3 text-[12.5px] text-[var(--text)] transition-colors duration-[var(--dur-micro)] hover:border-[var(--border-strong)]"
              @click="switcherOpen = !switcherOpen"
            >
              <Dices :size="14" class="shrink-0 text-[var(--text-faint)]" />
              <span class="truncate">{{ currentName }}</span>
              <ChevronDown :size="13" class="shrink-0 text-[var(--text-faint)]" />
            </button>
          </template>
          <div class="max-h-[280px] overflow-y-auto">
            <button
              v-for="wheel in wheels"
              :key="wheel.id"
              class="flex w-full items-center gap-2 rounded-[8px] px-2 py-1.5 text-left text-[13px] transition-colors duration-[var(--dur-micro)] hover:bg-[var(--bg-hover)]"
              :class="wheel.id === currentId ? 'font-semibold text-[var(--accent)]' : 'text-[var(--text)]'"
              @click="selectWheel(wheel.id)"
            >
              <span class="min-w-0 flex-1 truncate">{{ wheel.name }}</span>
              <span class="shrink-0 text-[11px] tabular-nums text-[var(--text-faint)]">{{ wheel.itemCount }} 项</span>
            </button>
          </div>
          <div class="my-1 border-t border-[var(--border)]" />
          <button
            class="flex w-full items-center gap-1.5 rounded-[8px] px-2 py-1.5 text-left text-[13px] text-[var(--text-muted)] transition-colors hover:bg-[var(--bg-hover)] hover:text-[var(--text)]"
            @click="openCreate"
          >
            <Plus :size="14" />
            新建转盘
          </button>
        </Popover>
        <Button variant="primary" @click="openCreate">
          <template #icon><Plus :size="14" /></template>
          新建转盘
        </Button>
      </div>
    </header>

    <!-- 加载中 -->
    <div v-if="!ready" class="flex min-h-0 flex-1 items-center justify-center">
      <div class="h-8 w-8 animate-spin rounded-full border-2 border-[var(--border-strong)] border-t-[var(--accent)]" />
    </div>

    <!-- 加载失败 -->
    <div v-else-if="failed" class="flex min-h-0 flex-1 items-center justify-center">
      <EmptyState title="加载失败" hint="网络似乎不太顺畅，稍后再试一次。" cta="重试" @action="load" />
    </div>

    <!-- 一个转盘都没有：首次引导 -->
    <div v-else-if="!wheels.length" class="flex min-h-0 flex-1 items-start justify-center pt-[12vh]">
      <div class="max-w-[420px]">
        <EmptyState
          title="还没有转盘"
          hint="创建一个转盘，从项目任务里挑几个纠结要不要做的，让转盘替你决定先做哪个。"
          cta="新建转盘"
          @action="openCreate"
        />
      </div>
    </div>

    <div v-else class="min-h-0 flex-1 overflow-y-auto p-4">
      <div class="mx-auto grid w-full max-w-[1080px] items-start gap-4 lg:grid-cols-[minmax(0,1fr)_380px]">
        <!-- 左：转盘本体 -->
        <section
          class="flex flex-col items-center rounded-[12px] border border-[var(--border)] bg-[var(--bg-surface)] px-4 py-8"
        >
          <div v-if="items.length === 0" class="flex h-[340px] flex-col items-center justify-center">
            <EmptyState
              title="转盘还是空的"
              hint="在右侧从任务列表里挑几个加入转盘（2 个起转，最多 24 个）。"
            />
          </div>
          <template v-else>
            <div class="relative w-full max-w-[400px]">
              <!-- 指针：固定在 12 点方向 -->
              <div
                class="absolute left-1/2 top-[-4px] z-10 h-0 w-0 -translate-x-1/2 border-x-[8px] border-t-[15px] border-x-transparent border-t-[var(--text-strong)] drop-shadow-[0_1px_1px_rgba(0,0,0,0.18)]"
              />
              <svg
                viewBox="0 0 200 200"
                class="block aspect-square w-full"
                :style="wheelStyle"
              >
                <template v-if="singleRing">
                  <circle cx="100" cy="100" r="72" fill="none" :stroke="segColor(0)" stroke-width="52" />
                </template>
                <template v-else>
                  <path
                    v-for="(item, i) in items"
                    :key="item.id"
                    :d="segPath(i)"
                    :fill="segColor(i)"
                    stroke="var(--bg-surface)"
                    stroke-width="1.2"
                  />
                </template>
                <g
                  v-for="(item, i) in items"
                  :key="`label-${item.id}`"
                  :transform="labelRotate(i)"
                  class="pointer-events-none"
                >
                  <text
                    x="100"
                    y="28"
                    text-anchor="middle"
                    dominant-baseline="central"
                    :font-size="labelSize()"
                    font-weight="600"
                    fill="#ffffff"
                    fill-opacity="0.96"
                  >{{ labelText(item.title) }}</text>
                </g>
              </svg>
              <!-- 中心开转按钮 -->
              <button
                class="absolute left-1/2 top-1/2 flex h-[72px] w-[72px] -translate-x-1/2 -translate-y-1/2 flex-col items-center justify-center gap-0.5 rounded-full border border-[var(--border)] bg-[var(--bg-surface)] text-[var(--accent)] shadow-[var(--shadow-soft)] transition-transform duration-[var(--dur-micro)] ease-[var(--ease-spring)] hover:scale-105 active:scale-[0.97] disabled:cursor-not-allowed disabled:opacity-70"
                :disabled="spinning"
                title="开转"
                @click="onSpin"
              >
                <span v-if="spinning" class="h-5 w-5 animate-spin rounded-full border-2 border-[var(--border-strong)] border-t-[var(--accent)]" />
                <template v-else>
                  <Dices :size="20" />
                  <span class="text-[11.5px] font-semibold">开转</span>
                </template>
              </button>
            </div>

            <!-- 本次结果 -->
            <Transition name="result-pop">
              <div
                v-if="lastResult"
                class="anim-view mt-6 flex max-w-full items-center gap-2 rounded-[10px] border border-[var(--border)] bg-[var(--bg-subtle)] px-4 py-2.5"
              >
                <span class="text-[15px]">🎉</span>
                <p class="truncate text-[13px] text-[var(--text-muted)]">
                  抽中了：<span class="font-semibold text-[var(--text-strong)]">{{ lastResult.taskTitle }}</span>
                </p>
              </div>
            </Transition>
          </template>
        </section>

        <!-- 右：参与任务 + 抽取记录 -->
        <div class="flex min-w-0 flex-col gap-4">
          <section class="rounded-[12px] border border-[var(--border)] bg-[var(--bg-surface)] p-4">
            <div class="flex items-center justify-between gap-2">
              <h3 class="text-[13px] font-bold text-[var(--text-strong)]">
                参与任务<span class="ml-1.5 font-normal tabular-nums text-[var(--text-faint)]">{{ items.length }}/24</span>
              </h3>
              <div class="flex items-center gap-0.5">
                <button
                  class="rounded-[6px] p-1.5 text-[var(--text-muted)] transition-colors hover:bg-[var(--bg-hover)] hover:text-[var(--text)] disabled:opacity-50"
                  :disabled="spinning || !detail"
                  title="重命名"
                  @click="openRename"
                >
                  <Pencil :size="14" />
                </button>
                <button
                  class="rounded-[6px] p-1.5 text-[var(--text-muted)] transition-colors hover:bg-[var(--bg-hover)] hover:text-[var(--danger)] disabled:opacity-50"
                  :disabled="spinning || !detail"
                  title="删除转盘"
                  @click="deleteOpen = true"
                >
                  <Trash2 :size="14" />
                </button>
              </div>
            </div>

            <ul v-if="items.length" class="mt-2 flex flex-col">
              <li
                v-for="item in items"
                :key="item.id"
                class="group flex h-9 items-center gap-2 rounded-[8px] px-2 transition-colors duration-[var(--dur-micro)] hover:bg-[var(--bg-hover)]"
              >
                <span class="min-w-0 flex-1 truncate text-[13px] text-[var(--text)]">{{ item.title }}</span>
                <button
                  class="shrink-0 rounded-[6px] p-1 text-[var(--text-faint)] opacity-0 transition-opacity hover:bg-[var(--bg-subtle)] hover:text-[var(--danger)] group-hover:opacity-100 disabled:opacity-40"
                  :disabled="busyItems || spinning"
                  title="移出转盘"
                  @click="removeItem(item)"
                >
                  <X :size="13" />
                </button>
              </li>
            </ul>
            <p v-else class="mt-2 px-2 py-3 text-[12.5px] text-[var(--text-faint)]">
              还没有任务参与，从下面挑几个吧。
            </p>

            <Popover :open="pickerOpen" placement="bottom-end" :width="320" @close="pickerOpen = false">
              <template #trigger>
                <button
                  class="mt-2 flex h-9 w-full items-center justify-center gap-1.5 rounded-[8px] border border-dashed border-[var(--border-strong)] text-[12.5px] text-[var(--text-muted)] transition-colors duration-[var(--dur-micro)] hover:border-[var(--accent)] hover:text-[var(--accent)] disabled:opacity-50"
                  :disabled="busyItems || spinning"
                  @click="pickerOpen = !pickerOpen"
                >
                  <Plus :size="14" />
                  添加任务
                </button>
              </template>
              <div class="flex flex-col gap-1.5">
                <div class="px-1 pt-1">
                  <Dropdown
                    :open="projectDropOpen"
                    placement="bottom-start"
                    :width="280"
                    :items="projectOptions"
                    @select="pickerProjectId = $event"
                    @close="projectDropOpen = false"
                  >
                    <template #trigger>
                      <button
                        class="flex h-8 w-full items-center gap-1.5 rounded-[8px] border border-[var(--control-border)] bg-[var(--bg-surface)] px-2.5 text-[12.5px] text-[var(--text)] transition-colors duration-[var(--dur-micro)] hover:border-[var(--border-strong)]"
                        @click="projectDropOpen = !projectDropOpen"
                      >
                        <Folder :size="14" class="shrink-0 text-[var(--text-faint)]" />
                        <span class="min-w-0 flex-1 truncate text-left">{{ pickerProjectLabel }}</span>
                        <ChevronDown :size="13" class="shrink-0 text-[var(--text-faint)]" />
                      </button>
                    </template>
                  </Dropdown>
                </div>
                <div class="px-1">
                  <Input v-model="pickerQuery" placeholder="搜索任务…" />
                </div>
                <div class="max-h-[260px] overflow-y-auto">
                  <button
                    v-for="task in pickerTasks"
                    :key="task.id"
                    class="flex w-full items-center gap-2 rounded-[8px] px-2 py-1.5 text-left text-[13px] text-[var(--text)] transition-colors duration-[var(--dur-micro)] hover:bg-[var(--bg-hover)]"
                    @click="addTask(task)"
                  >
                    <span class="min-w-0 flex-1 truncate">{{ task.displayTitle }}</span>
                    <span
                      v-if="!pickerProject"
                      class="shrink-0 text-[11px] text-[var(--text-faint)]"
                    >{{ task.projectName }}</span>
                  </button>
                  <p
                    v-if="!pickerTasks.length"
                    class="px-2 py-5 text-center text-[12px] text-[var(--text-faint)]"
                  >
                    {{ pickerEmptyHint }}
                  </p>
                </div>
              </div>
            </Popover>
          </section>

          <section class="rounded-[12px] border border-[var(--border)] bg-[var(--bg-surface)] p-4">
            <h3 class="text-[13px] font-bold text-[var(--text-strong)]">
              抽取记录<span class="ml-1.5 font-normal tabular-nums text-[var(--text-faint)]">{{ records.length }}</span>
            </h3>
            <ul v-if="records.length" class="mt-2 flex max-h-[340px] flex-col overflow-y-auto">
              <li
                v-for="record in records"
                :key="record.id"
                class="flex items-start gap-2.5 rounded-[8px] px-2 py-2 transition-colors duration-[var(--dur-micro)] hover:bg-[var(--bg-hover)]"
              >
                <span class="mt-[5px] h-1.5 w-1.5 shrink-0 rounded-full bg-[var(--accent)]" />
                <div class="min-w-0 flex-1">
                  <p class="truncate text-[13px] font-medium text-[var(--text-strong)]">{{ record.taskTitle }}</p>
                  <p class="mt-0.5 text-[11.5px] text-[var(--text-muted)]">
                    {{ recordTime(record.createdAt) }} · {{ record.itemCount }} 个任务参与
                  </p>
                </div>
              </li>
            </ul>
            <p v-else class="mt-2 px-2 py-4 text-center text-[12.5px] text-[var(--text-faint)]">
              还没有抽取记录，转一次试试。
            </p>
          </section>
        </div>
      </div>
    </div>

    <Dialog :open="createOpen" title="新建转盘" @close="createOpen = false">
      <Input v-model="createName" placeholder="转盘名称，如 本周纠结区" @keydown.enter="confirmCreate" />
      <template #footer>
        <Button @click="createOpen = false">取消</Button>
        <Button variant="primary" :disabled="creating" @click="confirmCreate">创建</Button>
      </template>
    </Dialog>

    <Dialog :open="renameOpen" title="重命名转盘" @close="renameOpen = false">
      <Input v-model="renameValue" @keydown.enter="confirmRename" />
      <template #footer>
        <Button @click="renameOpen = false">取消</Button>
        <Button variant="primary" :disabled="renaming" @click="confirmRename">保存</Button>
      </template>
    </Dialog>

    <Dialog :open="deleteOpen" title="删除转盘" @close="deleteOpen = false">
      <p class="text-[13px] text-[var(--text-muted)]">
        确定删除「{{ currentName }}」？抽取记录会一并不可见，此操作不可撤销。
      </p>
      <template #footer>
        <Button @click="deleteOpen = false">取消</Button>
        <Button variant="danger" :disabled="deleting" @click="confirmDelete">删除</Button>
      </template>
    </Dialog>
  </div>
</template>

<style scoped>
.result-pop-enter-active {
  transition: opacity 200ms ease, transform 200ms var(--ease-spring, ease);
}
.result-pop-enter-from {
  opacity: 0;
  transform: translateY(6px) scale(0.97);
}
</style>
