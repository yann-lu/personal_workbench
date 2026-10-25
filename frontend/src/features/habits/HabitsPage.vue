<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { format, subDays } from 'date-fns'
import { BarChart3, Plus, Trash2 } from 'lucide-vue-next'
import {
  checkinHabit,
  createHabit,
  listHabits,
  removeHabit,
  uncheckHabit,
} from '@/entities/habit/api'
import type { Habit, HabitDay, HabitStatus } from '@/entities/habit/types'
import type { TagColor } from '@/shared/types'
import Button from '@/shared/ui/Button.vue'
import Dialog from '@/shared/ui/Dialog.vue'
import EmptyState from '@/shared/ui/EmptyState.vue'
import Input from '@/shared/ui/Input.vue'
import { useToastStore } from '@/shared/ui/toast-store'
import HabitStatsPanel from './HabitStatsPanel.vue'

const toastStore = useToastStore()

/* ---------- 列表加载 ---------- */

const habits = ref<Habit[]>([])
const ready = ref(false)
const failed = ref(false)

async function load(): Promise<void> {
  failed.value = false
  try {
    habits.value = await listHabits()
  } catch {
    failed.value = true
  } finally {
    ready.value = true
  }
}

onMounted(() => {
  void load()
})

/* ---------- 色盘 ---------- */

const colors: TagColor[] = ['gray', 'red', 'orange', 'amber', 'green', 'teal', 'blue', 'purple']

function swatch(color: TagColor): string {
  return `var(--tag-${color}-dot)`
}

/* ---------- 新建习惯 ---------- */

const createOpen = ref(false)
const newName = ref('')
const newColor = ref<TagColor>('gray')
const creating = ref(false)

function openCreate(): void {
  newName.value = ''
  newColor.value = 'gray'
  createOpen.value = true
}

function closeCreate(): void {
  if (!creating.value) createOpen.value = false
}

async function confirmCreate(): Promise<void> {
  const name = newName.value.trim()
  if (!name || creating.value) return
  creating.value = true
  try {
    const habit = await createHabit({ name, color: newColor.value })
    habits.value = [...habits.value, habit]
    createOpen.value = false
    toastStore.success(`已创建「${habit.name}」`)
  } catch {
    toastStore.error('创建习惯失败，请稍后重试')
  } finally {
    creating.value = false
  }
}

/* ---------- 删除 ---------- */

const removing = ref(new Set<string>())

async function onDelete(habit: Habit): Promise<void> {
  if (removing.value.has(habit.id)) return
  removing.value.add(habit.id)
  const backup = habits.value
  habits.value = habits.value.filter((h) => h.id !== habit.id)
  try {
    await removeHabit(habit.id)
    toastStore.success(`已删除「${habit.name}」`)
  } catch {
    habits.value = backup
    toastStore.error('删除习惯失败，请稍后重试')
  } finally {
    removing.value.delete(habit.id)
  }
}

/* ---------- 近 7 天快速打卡 ---------- */

const WEEKDAYS = ['日', '一', '二', '三', '四', '五', '六'] as const

const quickDays = computed<{ date: string; label: string }[]>(() => {
  const today = new Date()
  return Array.from({ length: 7 }, (_, i) => {
    const d = subDays(today, 6 - i)
    const date = format(d, 'yyyy-MM-dd')
    return { date, label: i === 6 ? '今' : WEEKDAYS[d.getDay()] }
  })
})

function dayOf(habit: Habit, date: string): HabitDay | undefined {
  return habit.heatmap.find((d) => d.date === date)
}

/**
 * 打卡状态机（乐观更新）：
 * - 左键：done(默认强度3)；已是 done 则取消
 * - 右键/长按：skip（生病）；已是 skip 则取消
 * done 与 skip 之间互相切换。
 */
const pendingToggles = ref(new Set<string>())

function recomputeStats(habit: Habit): void {
  const days = habit.heatmap
  const todayText = days.length > 0 ? days[days.length - 1].date : format(new Date(), 'yyyy-MM-dd')
  const todayEntry = days.find((d) => d.date === todayText)
  habit.checkedToday = todayEntry?.status === 'done'

  // 连击：今天无记录从昨天起数；done 计数，skip 透明
  let streak = 0
  let i = days.findIndex((d) => d.date === todayText)
  if (i >= 0 && days[i].status === null) i -= 1
  while (i >= 0 && days[i].status !== null) {
    if (days[i].status === 'done') streak += 1
    i -= 1
  }
  habit.streak = streak

  const monthPrefix = format(new Date(), 'yyyy-MM')
  habit.monthCount = days.filter((d) => d.status === 'done' && d.date.startsWith(monthPrefix)).length
}

async function applyStatus(habit: Habit, date: string, target: HabitStatus): Promise<void> {
  const key = `${habit.id}:${date}`
  if (pendingToggles.value.has(key)) return
  const entry = dayOf(habit, date)
  if (!entry) return

  // 同状态再点 = 取消
  if (entry.status === target) {
    pendingToggles.value.add(key)
    const prev = { status: entry.status, intensity: entry.intensity }
    entry.status = null
    entry.intensity = null
    recomputeStats(habit)
    try {
      await uncheckHabit(habit.id, date)
    } catch {
      entry.status = prev.status
      entry.intensity = prev.intensity
      recomputeStats(habit)
      toastStore.error('操作失败，请稍后重试')
    } finally {
      pendingToggles.value.delete(key)
    }
    return
  }

  pendingToggles.value.add(key)
  const prev = { status: entry.status, intensity: entry.intensity }
  const intensity = target === 'done' ? entry.intensity ?? 3 : null
  entry.status = target
  entry.intensity = intensity
  recomputeStats(habit)
  try {
    const res = await checkinHabit(habit.id, { date, status: target, intensity })
    entry.status = res.status
    entry.intensity = res.intensity
    recomputeStats(habit)
  } catch {
    entry.status = prev.status
    entry.intensity = prev.intensity
    recomputeStats(habit)
    toastStore.error('打卡失败，请稍后重试')
  } finally {
    pendingToggles.value.delete(key)
  }
}

function onLeftClick(habit: Habit, date: string): void {
  void applyStatus(habit, date, 'done')
}

function onRightClick(habit: Habit, date: string, ev: MouseEvent): void {
  ev.preventDefault()
  void applyStatus(habit, date, 'skip')
}

/* ---------- done 后调整强度（今日格的小加号） ---------- */

const intensityPickerFor = ref<string | null>(null)

async function setIntensity(habit: Habit, date: string, intensity: number): Promise<void> {
  const entry = dayOf(habit, date)
  if (!entry || entry.status !== 'done') return
  const prev = entry.intensity
  entry.intensity = intensity
  try {
    await checkinHabit(habit.id, { date, status: 'done', intensity })
  } catch {
    entry.intensity = prev
    toastStore.error('强度更新失败')
  } finally {
    intensityPickerFor.value = null
  }
}

/* ---------- 统计面板展开 ---------- */

const expanded = ref(new Set<string>())
const panelRefs = ref<Record<string, InstanceType<typeof HabitStatsPanel> | null>>({})

function toggleStats(habit: Habit): void {
  if (expanded.value.has(habit.id)) {
    expanded.value.delete(habit.id)
  } else {
    expanded.value.add(habit.id)
    // 等 DOM 渲染后激活懒加载
    requestAnimationFrame(() => panelRefs.value[habit.id]?.activate())
  }
}

/* ---------- 热力图（保留，skip 用虚框） ---------- */

function heatmapCells(habit: Habit): (HabitDay | null)[] {
  if (habit.heatmap.length === 0) return []
  const first = new Date(habit.heatmap[0].date)
  const pad = (first.getDay() + 6) % 7
  return [...Array.from({ length: pad }, () => null), ...habit.heatmap]
}
</script>

<template>
  <div class="h-full overflow-y-auto">
    <div class="w-full max-w-[880px] px-8 pt-10 pb-10 anim-view">
      <header class="mb-8 flex items-start justify-between gap-4">
        <div>
          <h2 class="text-[22px] font-bold tracking-tight text-[var(--text-strong)]">习惯</h2>
          <p class="mt-1 text-[12px] text-[var(--text-faint)]">左键完成 · 右键标记跳过（生病不断连击）</p>
        </div>
        <Button variant="primary" @click="openCreate">
          <template #icon><Plus :size="16" /></template>
          新建习惯
        </Button>
      </header>

      <div v-if="!ready" aria-hidden="true">
        <div v-for="i in 2" :key="i" class="border-b border-[var(--border)] py-5">
          <div class="h-3 w-40 animate-pulse rounded-[5px] bg-[var(--bg-subtle)]"></div>
          <div class="mt-4 h-[18px] w-[240px] animate-pulse rounded-[5px] bg-[var(--bg-subtle)]"></div>
        </div>
      </div>

      <div v-else-if="failed">
        <EmptyState title="习惯加载失败" hint="请检查网络后重试。" cta="重试" @action="load()" />
      </div>

      <div v-else-if="habits.length === 0">
        <EmptyState title="还没有习惯" />
      </div>

      <div v-else>
        <article
          v-for="habit in habits"
          :key="habit.id"
          class="group -mx-8 border-b border-[var(--border)] px-8 py-5 transition-colors duration-[var(--dur-micro)] last:border-b-0 hover:bg-[var(--bg-hover)]"
        >
          <div class="flex items-center gap-2.5">
            <span class="h-2.5 w-2.5 shrink-0 rounded-full" :style="{ background: swatch(habit.color) }" />
            <h3 class="min-w-0 flex-1 truncate text-[14px] font-semibold text-[var(--text-strong)]">
              {{ habit.name }}
            </h3>
            <span class="shrink-0 text-[12px] text-[var(--text-muted)]">
              连击
              <span class="font-semibold tabular-nums text-[var(--text-strong)]">{{ habit.streak }}</span>
              · 本月
              <span class="font-semibold tabular-nums text-[var(--text-strong)]">{{ habit.monthCount }}</span>
            </span>
            <button
              class="shrink-0 rounded-[8px] p-1.5 text-[var(--text-muted)] transition-colors hover:bg-[var(--bg-hover)] hover:text-[var(--accent)]"
              :class="expanded.has(habit.id) ? 'text-[var(--accent)]' : ''"
              aria-label="统计"
              @click="toggleStats(habit)"
            >
              <BarChart3 :size="14" />
            </button>
            <button
              class="shrink-0 rounded-[8px] p-1.5 text-[var(--text-muted)] opacity-0 transition-all duration-[var(--dur-micro)] hover:bg-[var(--bg-hover)] hover:text-[var(--danger)] focus-visible:opacity-100 group-hover:opacity-100"
              :class="removing.has(habit.id) ? 'pointer-events-none opacity-40' : ''"
              aria-label="删除习惯"
              @click="onDelete(habit)"
            >
              <Trash2 :size="14" />
            </button>
          </div>

          <!-- 近 7 天快速打卡 -->
          <div class="mt-3.5 flex items-end gap-2">
            <div
              v-for="day in quickDays"
              :key="day.date"
              class="relative flex w-[24px] flex-col items-center gap-1.5"
            >
              <button
                class="h-[18px] w-[18px] rounded-full border transition-all duration-[var(--dur-micro)]"
                :class="[
                  pendingToggles.has(`${habit.id}:${day.date}`) ? 'opacity-50' : '',
                  dayOf(habit, day.date)?.status === 'done'
                    ? 'border-transparent'
                    : dayOf(habit, day.date)?.status === 'skip'
                      ? 'border-dashed border-[var(--border-strong)]'
                      : 'border-[var(--border-strong)] hover:border-[var(--text-faint)] active:scale-90',
                ]"
                :style="
                  dayOf(habit, day.date)?.status === 'done'
                    ? { background: swatch(habit.color) }
                    : undefined
                "
                :title="`${day.date}：左键完成，右键跳过`"
                @click="onLeftClick(habit, day.date)"
                @contextmenu="onRightClick(habit, day.date, $event)"
              />
              <!-- done 后点击小圆点调强度（仅今天） -->
              <button
                v-if="dayOf(habit, day.date)?.status === 'done'"
                class="absolute -right-1 -top-1 flex h-3 w-3 items-center justify-center rounded-full bg-[var(--bg-surface)] text-[8px] font-bold text-[var(--text-muted)] shadow-sm"
                :title="'调整强度'"
                @click.stop="intensityPickerFor = intensityPickerFor === `${habit.id}:${day.date}` ? null : `${habit.id}:${day.date}`"
              >
                {{ dayOf(habit, day.date)?.intensity }}
              </button>
              <span
                class="text-[11px] leading-none"
                :class="day.label === '今' ? 'font-semibold text-[var(--accent)]' : 'text-[var(--text-faint)]'"
              >{{ day.label }}</span>

              <!-- 强度选择气泡 -->
              <div
                v-if="intensityPickerFor === `${habit.id}:${day.date}`"
                class="absolute -top-9 z-10 flex gap-1 rounded-lg border border-[var(--border)] bg-[var(--bg-surface)] p-1 shadow-lg"
              >
                <button
                  v-for="n in 5"
                  :key="n"
                  class="flex h-5 w-5 items-center justify-center rounded text-[10px]"
                  :class="n === dayOf(habit, day.date)?.intensity ? 'bg-[var(--bg-selected)] font-bold' : 'hover:bg-[var(--bg-hover)]'"
                  @click.stop="setIntensity(habit, day.date, n)"
                >
                  {{ n }}
                </button>
              </div>
            </div>
          </div>

          <!-- 统计四件套（懒展开） -->
          <HabitStatsPanel
            v-if="expanded.has(habit.id)"
            :ref="(el) => (panelRefs[habit.id] = el as InstanceType<typeof HabitStatsPanel> | null)"
            :habit-id="habit.id"
            :color="habit.color"
          />
        </article>
      </div>
    </div>
  </div>

  <Dialog :open="createOpen" title="新建习惯" @close="closeCreate">
    <Input v-model="newName" placeholder="习惯名称，如 刷题" @keydown.enter="confirmCreate" />
    <div class="mt-4 flex items-center gap-1.5">
      <button
        v-for="c in colors"
        :key="c"
        type="button"
        class="flex h-7 w-7 items-center justify-center rounded-[8px] transition-colors duration-[var(--dur-micro)] hover:bg-[var(--bg-hover)]"
        :class="newColor === c ? 'bg-[var(--bg-selected)]' : ''"
        :aria-label="`颜色 ${c}`"
        @click="newColor = c"
      >
        <span
          class="h-3.5 w-3.5 rounded-full"
          :style="{
            background: swatch(c),
            boxShadow: newColor === c ? '0 0 0 2px var(--bg-surface), 0 0 0 3.5px var(--accent)' : 'none',
          }"
        />
      </button>
    </div>
    <template #footer>
      <Button @click="closeCreate">取消</Button>
      <Button variant="primary" :loading="creating" :disabled="!newName.trim()" @click="confirmCreate">创建</Button>
    </template>
  </Dialog>
</template>
