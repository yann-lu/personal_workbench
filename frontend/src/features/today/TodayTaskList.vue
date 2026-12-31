<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { CalendarDays, Check, ChevronRight, Clock3, RotateCcw } from 'lucide-vue-next'
import {
  completeStandaloneTask,
  convertStandaloneTask,
  reopenStandaloneTask,
  updateStandaloneTask,
} from '@/entities/today/api'
import { useTodayStore } from '@/entities/today/store'
import type { StandaloneCategory, StandaloneTask, TodayTask } from '@/entities/today/types'
import { useInboxStore } from '@/entities/inbox/store'
import type { InboxItem } from '@/entities/inbox/types'
import { taskApi } from '@/entities/task/api'
import { useProjectStore } from '@/entities/project/store'
import Dialog from '@/shared/ui/Dialog.vue'
import Button from '@/shared/ui/Button.vue'
import Input from '@/shared/ui/Input.vue'
import { useToastStore } from '@/shared/ui/toast-store'
import TodayTaskRow from './TodayTaskRow.vue'
import {
  projectRow,
  standaloneRow,
  type UnifiedTaskRow,
} from './today-rows'

const props = withDefaults(
  defineProps<{
    mode?: 'home' | 'work'
  }>(),
  { mode: 'work' },
)

const route = useRoute()
const router = useRouter()
const todayStore = useTodayStore()
const inboxStore = useInboxStore()
const projectStore = useProjectStore()
const toastStore = useToastStore()

const filter = computed<'today' | 'unscheduled'>(() =>
  props.mode === 'work' && route.query.filter === 'unscheduled' ? 'unscheduled' : 'today',
)
const loading = ref(!todayStore.loaded)
const todayError = ref('')
const inboxLoading = ref(false)
const inboxError = ref('')
const menuOpenId = ref<string | null>(null)
const busyKey = ref<string | null>(null)
const schedulingId = ref<string | null>(null)
const upcomingOpen = ref(false)
const completedOpen = ref(false)

const editTarget = ref<StandaloneTask | null>(null)
const editTitle = ref('')
const editDate = ref('')
const editCategory = ref<StandaloneCategory>('')
const editError = ref('')
const savingEdit = ref(false)

const convertTarget = ref<StandaloneTask | null>(null)
const convertProjectId = ref('')
const convertError = ref('')
const converting = ref(false)

const todayText = computed(() => localDate(new Date()))

function localDate(date: Date): string {
  const y = date.getFullYear()
  const m = String(date.getMonth() + 1).padStart(2, '0')
  const d = String(date.getDate()).padStart(2, '0')
  return `${y}-${m}-${d}`
}

function projectName(task: TodayTask): string {
  return projectStore.getById(task.projectId)?.name || '项目任务'
}

function shortDate(value: string): string {
  const match = /^(\d{4})-(\d{2})-(\d{2})/.exec(value)
  return match ? `${Number(match[2])}月${Number(match[3])}日` : value
}

const overdueRows = computed<UnifiedTaskRow[]>(() => [
  ...todayStore.standaloneOverdue.map((task) =>
    standaloneRow(task, todayText.value, 'overdue'),
  ),
  ...todayStore.overdue.map((task) =>
    projectRow(task, todayText.value, 'overdue', projectName(task)),
  ),
])
const todayRows = computed<UnifiedTaskRow[]>(() => [
  ...todayStore.standaloneToday.map((task) =>
    standaloneRow(task, todayText.value, 'today'),
  ),
  ...todayStore.today.map((task) =>
    projectRow(task, todayText.value, 'today', projectName(task)),
  ),
])
const activeRows = computed<UnifiedTaskRow[]>(() => [...overdueRows.value, ...todayRows.value])
const upcomingRows = computed<UnifiedTaskRow[]>(() =>
  todayStore.standaloneUpcoming.map((task) =>
    standaloneRow(task, todayText.value, 'upcoming'),
  ),
)
const completedRows = computed<UnifiedTaskRow[]>(() => [
  ...todayStore.standaloneCompleted.map((task) =>
    standaloneRow(task, todayText.value, 'completed'),
  ),
  ...todayStore.completedProject.map((task) =>
    projectRow(task, todayText.value, 'completed', projectName(task)),
  ),
])

async function loadToday(force = false): Promise<void> {
  loading.value = !todayStore.loaded
  todayError.value = ''
  try {
    await todayStore.fetch(force)
  } catch {
    todayError.value = '今天的任务加载失败，请重试。'
  } finally {
    loading.value = false
  }
}

async function loadUnscheduled(): Promise<void> {
  if (inboxLoading.value) return
  inboxLoading.value = true
  inboxError.value = ''
  try {
    await inboxStore.fetch(true)
  } catch {
    inboxError.value = '未安排记录加载失败，请重试。'
  } finally {
    inboxLoading.value = false
  }
}

function setFilter(next: 'today' | 'unscheduled'): void {
  if (props.mode !== 'work' || filter.value === next) return
  const query = { ...route.query }
  if (next === 'unscheduled') query.filter = 'unscheduled'
  else delete query.filter
  void router.replace({ path: route.path, query })
}

function closeMenu(): void {
  menuOpenId.value = null
}

function toggleMenu(key: string): void {
  menuOpenId.value = menuOpenId.value === key ? null : key
}

function openProjectTask(task: TodayTask): void {
  const from = encodeURIComponent('/today')
  void router.push(`/p/${task.projectId}/task/${task.id}?from=${from}`)
}

function openRow(row: UnifiedTaskRow): void {
  if (row.source === 'project' && row.project) openProjectTask(row.project)
  else if (row.standalone) openEdit(row.standalone)
}

async function refreshQuietly(): Promise<void> {
  try {
    await todayStore.refresh()
  } catch {
    toastStore.error('列表刷新失败，请稍后重试')
  }
}

async function toggleStandalone(task: StandaloneTask, wasCompleted: boolean): Promise<void> {
  const key = `standalone-${task.id}`
  if (busyKey.value) return
  busyKey.value = key
  try {
    if (wasCompleted) {
      await reopenStandaloneTask(task.id)
      toastStore.success(`已撤销完成「${task.title}」`)
    } else {
      await completeStandaloneTask(task.id)
      toastStore.success(`已完成「${task.title}」`)
    }
    await refreshQuietly()
  } catch {
    toastStore.error(wasCompleted ? '撤销失败，请稍后重试' : '完成失败，请稍后重试')
  } finally {
    busyKey.value = null
  }
}

async function toggleProject(task: TodayTask, reopen: boolean): Promise<void> {
  const key = `project-${task.id}-${reopen ? 'reopen' : 'done'}`
  if (busyKey.value) return
  if (reopen && !task.todoOptionId) {
    toastStore.error('该项目没有配置待办状态，无法撤销完成')
    return
  }
  busyKey.value = key
  try {
    await taskApi.setField(
      task.id,
      task.statusFieldId,
      reopen ? task.todoOptionId! : task.doneOptionId,
    )
    toastStore.success(reopen ? `已撤销完成「${task.title}」` : `已完成「${task.title}」`)
    await refreshQuietly()
  } catch {
    toastStore.error(reopen ? '撤销失败，请稍后重试' : '完成失败，请稍后重试')
  } finally {
    busyKey.value = null
  }
}

function onToggle(row: UnifiedTaskRow): void {
  if (row.standalone) void toggleStandalone(row.standalone, row.completed)
  else if (row.project) void toggleProject(row.project, row.completed)
}

function openEdit(task: StandaloneTask): void {
  closeMenu()
  editTarget.value = task
  editTitle.value = task.title
  editDate.value = task.scheduledDate
  editCategory.value = task.category
  editError.value = ''
}

async function saveEdit(): Promise<void> {
  const target = editTarget.value
  if (!target || savingEdit.value) return
  const title = editTitle.value.trim()
  if (!title) {
    editError.value = '标题不能为空'
    return
  }
  savingEdit.value = true
  editError.value = ''
  try {
    const scheduled = editDate.value || null
    await updateStandaloneTask(target.id, {
      title,
      scheduledDate: scheduled,
      category: scheduled ? editCategory.value || null : null,
    })
    editTarget.value = null
    toastStore.success(scheduled ? '任务已更新' : '已设为未安排，可在“未安排”筛选中找回')
    await refreshQuietly()
  } catch {
    editError.value = '保存失败，内容已保留，请稍后重试'
  } finally {
    savingEdit.value = false
  }
}

async function rescheduleStandalone(
  task: StandaloneTask,
  date: string | null,
): Promise<void> {
  closeMenu()
  if (busyKey.value) return
  busyKey.value = `reschedule-${task.id}`
  try {
    await updateStandaloneTask(task.id, {
      title: task.title,
      scheduledDate: date,
      category: date ? task.category || null : null,
    })
    if (!date) {
      toastStore.success('已设为未安排，可在“未安排”筛选中找回')
    } else if (date === todayText.value) {
      toastStore.success('已改回今天')
    } else {
      toastStore.success(`已改到 ${shortDate(date)}`)
    }
    await refreshQuietly()
  } catch {
    toastStore.error('改期失败，请稍后重试')
  } finally {
    busyKey.value = null
  }
}

function openConvert(task: StandaloneTask): void {
  closeMenu()
  convertTarget.value = task
  convertProjectId.value = projectStore.active[0]?.id || ''
  convertError.value = ''
}

async function confirmConvert(): Promise<void> {
  const target = convertTarget.value
  if (!target || converting.value) return
  if (!convertProjectId.value) {
    convertError.value = '请先选择一个项目'
    return
  }
  converting.value = true
  convertError.value = ''
  try {
    const projectNameText = projectStore.getById(convertProjectId.value)?.name || '所选项目'
    await convertStandaloneTask(target.id, convertProjectId.value)
    convertTarget.value = null
    toastStore.success(`已关联到「${projectNameText}」，作为项目任务保留原日期`)
    await refreshQuietly()
  } catch {
    convertError.value = '关联失败，原独立任务未丢失，请稍后重试'
  } finally {
    converting.value = false
  }
}

async function scheduleToday(item: InboxItem): Promise<void> {
  if (schedulingId.value) return
  schedulingId.value = item.id
  try {
    await updateStandaloneTask(item.id, {
      title: item.title,
      scheduledDate: todayText.value,
      category: null,
    })
    await Promise.allSettled([inboxStore.fetch(true), todayStore.refresh()])
    toastStore.success('已安排到今天')
  } catch {
    toastStore.error('安排失败，记录仍保留在未安排中')
  } finally {
    schedulingId.value = null
  }
}

function onDocumentClick(): void {
  closeMenu()
}

function onStewardChanged(): void {
  void loadToday(true)
  if (props.mode === 'work') void loadUnscheduled()
}

watch(filter, (value) => {
  if (props.mode === 'work' && value === 'unscheduled') void loadUnscheduled()
})

onMounted(() => {
  document.addEventListener('click', onDocumentClick)
  window.addEventListener('workbench:steward-changed', onStewardChanged)
  if (!projectStore.loaded) projectStore.load().catch(() => {})
  void loadToday(true)
  if (props.mode === 'work') {
    if (filter.value === 'unscheduled') void loadUnscheduled()
    else inboxStore.fetch(true).catch(() => {})
  }
})

onBeforeUnmount(() => {
  document.removeEventListener('click', onDocumentClick)
  window.removeEventListener('workbench:steward-changed', onStewardChanged)
})
</script>

<template>
  <section class="task-board" :class="{ 'home-board': mode === 'home' }" aria-label="今天的任务">
    <div class="board-head">
      <div class="board-title">
        <h2>{{ mode === 'home' ? '今天要做' : '今天的任务' }}</h2>
        <p v-if="mode === 'work'">独立任务与项目到期任务都在这里处理。</p>
      </div>
      <span class="count-pill">{{ activeRows.length }} 项待做</span>
    </div>

    <div v-if="mode === 'work'" class="task-filter" role="tablist" aria-label="任务筛选">
      <button
        type="button"
        role="tab"
        :aria-selected="filter === 'today'"
        :class="{ active: filter === 'today' }"
        @click="setFilter('today')"
      >
        今天
      </button>
      <button
        type="button"
        role="tab"
        :aria-selected="filter === 'unscheduled'"
        :class="{ active: filter === 'unscheduled' }"
        @click="setFilter('unscheduled')"
      >
        未安排
        <span v-if="inboxStore.loaded && inboxStore.count">{{ inboxStore.count }}</span>
      </button>
    </div>

    <div v-if="mode === 'work' && filter === 'unscheduled'" class="unscheduled-view">
      <p v-if="inboxError" class="inline-alert" role="alert">
        {{ inboxError }}<button type="button" @click="loadUnscheduled">重试</button>
      </p>
      <div v-else-if="inboxLoading && !inboxStore.loaded" class="skeleton-list" aria-hidden="true">
        <span v-for="i in 3" :key="i" />
      </div>
      <div v-else-if="inboxStore.items.length" class="unscheduled-list">
        <div v-for="item in inboxStore.items" :key="item.id" class="unscheduled-row">
          <span class="unscheduled-title">{{ item.title }}</span>
          <button
            type="button"
            class="schedule-today"
            :disabled="schedulingId === item.id"
            @click="scheduleToday(item)"
          >
            <CalendarDays :size="13" />
            {{ schedulingId === item.id ? '安排中…' : '安排今天' }}
          </button>
        </div>
      </div>
      <div v-else class="empty-block">
        <span class="empty-icon"><Check :size="17" /></span>
        <p>没有未安排的记录。把今天任务设为“未安排”后，会保存在这里。</p>
      </div>
    </div>

    <template v-else>
      <p v-if="todayError" class="inline-alert" role="alert">
        {{ todayError }}<button type="button" @click="loadToday(true)">重试</button>
      </p>
      <div v-else-if="loading" class="skeleton-list" aria-hidden="true">
        <span v-for="i in 3" :key="i" />
      </div>
      <template v-else>
        <div v-if="activeRows.length" class="task-list">
          <TodayTaskRow
            v-for="row in activeRows"
            :key="row.key"
            :row="row"
            :busy="Boolean(busyKey)"
            :menu-open="menuOpenId === row.key"
            @toggle="onToggle"
            @open="openRow"
            @edit="openEdit"
            @toggle-menu="toggleMenu"
            @reschedule="rescheduleStandalone"
            @convert="openConvert"
          />
        </div>
        <div v-else class="empty-block">
          <span class="empty-icon"><Check :size="17" /></span>
          <p>今天还没有待做。写下一件事，回车就会出现在这里。</p>
        </div>

        <div v-if="mode === 'work' && upcomingRows.length" class="collapsed-section">
          <button
            type="button"
            class="collapse-head"
            :aria-expanded="upcomingOpen"
            @click="upcomingOpen = !upcomingOpen"
          >
            <span><ChevronRight :size="14" :class="{ open: upcomingOpen }" />之后安排</span>
            <span>{{ upcomingRows.length }} 项</span>
          </button>
          <div v-if="upcomingOpen" class="task-list">
            <TodayTaskRow
              v-for="row in upcomingRows"
              :key="row.key"
              :row="row"
              :busy="Boolean(busyKey)"
              :menu-open="menuOpenId === row.key"
              @toggle="onToggle"
              @open="openRow"
              @edit="openEdit"
              @toggle-menu="toggleMenu"
              @reschedule="rescheduleStandalone"
              @convert="openConvert"
            />
          </div>
        </div>

        <div v-if="completedRows.length" class="collapsed-section completed-section">
          <button
            type="button"
            class="collapse-head"
            :aria-expanded="completedOpen"
            @click="completedOpen = !completedOpen"
          >
            <span><ChevronRight :size="14" :class="{ open: completedOpen }" />今天已完成</span>
            <span>{{ completedRows.length }} 项</span>
          </button>
          <div v-if="completedOpen" class="task-list">
            <TodayTaskRow
              v-for="row in completedRows"
              :key="row.key"
              :row="row"
              :busy="Boolean(busyKey)"
              :menu-open="false"
              @toggle="onToggle"
              @open="openRow"
              @edit="openEdit"
              @toggle-menu="toggleMenu"
              @reschedule="rescheduleStandalone"
              @convert="openConvert"
            />
          </div>
        </div>
      </template>
    </template>
  </section>

  <Dialog :open="editTarget !== null" title="编辑任务" @close="editTarget = null">
    <div class="dialog-form">
      <label>
        标题
        <Input v-model="editTitle" aria-label="任务标题" @keydown.enter="saveEdit" />
      </label>
      <label>
        安排日期
        <input v-model="editDate" type="date" class="native-field" aria-label="安排日期" />
        <small>留空保存后会设为未安排；可在任务列表的“未安排”筛选中找回。</small>
      </label>
      <label>
        可选类型
        <select v-model="editCategory" class="native-field" aria-label="可选类型">
          <option value="">不分类</option>
          <option value="followup">跟进</option>
          <option value="test">测试</option>
          <option value="temp">临时</option>
        </select>
      </label>
      <p v-if="editError" class="form-error" role="alert">{{ editError }}</p>
    </div>
    <template #footer>
      <Button @click="editTarget = null">取消</Button>
      <Button variant="primary" :loading="savingEdit" :disabled="!editTitle.trim()" @click="saveEdit">
        保存
      </Button>
    </template>
  </Dialog>

  <Dialog :open="convertTarget !== null" title="关联到项目" @close="convertTarget = null">
    <div class="dialog-form">
      <p class="dialog-copy">
        将「{{ convertTarget?.title }}」转为所选项目的正式任务，并保留原安排日期为截止日期。
        原独立记录会标记为已处理。
      </p>
      <label>
        目标项目
        <select v-model="convertProjectId" class="native-field" aria-label="目标项目">
          <option value="" disabled>选择项目</option>
          <option v-for="project in projectStore.active" :key="project.id" :value="project.id">
            {{ project.name }}
          </option>
        </select>
      </label>
      <p v-if="!projectStore.active.length" class="form-hint">
        还没有活跃项目。请先到「工作」新建项目。
      </p>
      <p v-if="convertError" class="form-error" role="alert">{{ convertError }}</p>
    </div>
    <template #footer>
      <Button @click="convertTarget = null">取消</Button>
      <Button
        variant="primary"
        :loading="converting"
        :disabled="!convertProjectId"
        @click="confirmConvert"
      >
        关联任务
      </Button>
    </template>
  </Dialog>
</template>

<style scoped>
.task-board {
  padding: 15px 17px 13px;
  border: 1px solid var(--border);
  border-radius: 14px;
  background: var(--bg-surface);
  box-shadow: var(--shadow-soft);
}
.home-board {
  padding-bottom: 10px;
}
.board-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 14px;
}
.board-title h2 {
  color: var(--text-strong);
  font-size: 15px;
  font-weight: 720;
}
.board-title p {
  margin-top: 2px;
  color: var(--text-muted);
  font-size: 11.5px;
  line-height: 1.5;
}
.count-pill {
  flex: none;
  padding: 3px 8px;
  border-radius: 999px;
  background: var(--bg-subtle);
  color: var(--text-muted);
  font-size: 10.5px;
  font-weight: 600;
}
.task-filter {
  display: flex;
  gap: 4px;
  margin-top: 12px;
  padding-bottom: 10px;
  border-bottom: 1px solid var(--border);
}
.task-filter button {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 30px;
  padding: 0 10px;
  border-radius: 8px;
  color: var(--text-muted);
  font-size: 11.5px;
  font-weight: 600;
}
.task-filter button:hover {
  background: var(--bg-subtle);
  color: var(--text-strong);
}
.task-filter button.active {
  background: var(--accent-soft);
  color: var(--accent);
  font-weight: 700;
}
.task-filter button span {
  padding: 0 5px;
  border-radius: 999px;
  background: var(--bg-surface);
  font-size: 10px;
}
.task-list {
  display: grid;
}
.skeleton-list {
  display: grid;
  gap: 1px;
  padding-top: 8px;
}
.skeleton-list span {
  height: 48px;
  border-radius: 8px;
  background: linear-gradient(90deg, var(--bg-app), var(--bg-subtle), var(--bg-app));
  background-size: 200% 100%;
  animation: shimmer 1.4s linear infinite;
}
@keyframes shimmer {
  to {
    background-position: -200% 0;
  }
}
.empty-block {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 18px 2px 5px;
  color: var(--text-muted);
  font-size: 12px;
}
.empty-icon {
  display: grid;
  width: 30px;
  height: 30px;
  flex: none;
  place-items: center;
  border-radius: 9px;
  background: var(--bg-subtle);
  color: var(--text-muted);
}
.collapsed-section {
  margin-top: 6px;
  padding-top: 6px;
  border-top: 1px solid var(--border);
}
.completed-section {
  margin-top: 2px;
  border-top: 0;
}
.collapse-head {
  display: flex;
  width: 100%;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  min-height: 32px;
  padding: 3px 2px;
  color: var(--text-muted);
  font-size: 11.5px;
  font-weight: 600;
}
.collapse-head > span {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}
.collapse-head > span:last-child {
  color: var(--text-faint);
  font-size: 10.5px;
  font-weight: 500;
}
.collapse-head svg {
  transition: transform 140ms ease;
}
.collapse-head svg.open {
  transform: rotate(90deg);
}
.collapse-head:hover {
  color: var(--text-strong);
}
.inline-alert {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 7px;
  margin-top: 10px;
  padding: 8px 10px;
  border-radius: 8px;
  background: var(--tag-red-soft);
  color: var(--tag-red-text);
  font-size: 11.5px;
}
.inline-alert button {
  color: inherit;
  font-weight: 700;
  text-decoration: underline;
}
.unscheduled-list {
  display: grid;
  padding-top: 6px;
}
.unscheduled-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 48px;
  padding: 6px 0;
  border-bottom: 1px solid var(--border);
}
.unscheduled-row:last-child {
  border-bottom: 0;
}
.unscheduled-title {
  min-width: 0;
  overflow: hidden;
  color: var(--text);
  font-size: 13px;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.schedule-today {
  display: inline-flex;
  flex: none;
  align-items: center;
  gap: 4px;
  height: 29px;
  padding: 0 9px;
  border: 1px solid var(--border);
  border-radius: 8px;
  color: var(--text-muted);
  font-size: 11px;
  font-weight: 600;
}
.schedule-today:hover:not(:disabled) {
  border-color: var(--accent);
  background: var(--accent-soft);
  color: var(--accent);
}
.schedule-today:disabled {
  opacity: 0.55;
}
.dialog-form {
  display: grid;
  gap: 12px;
}
.dialog-form label {
  display: grid;
  gap: 5px;
  color: var(--text-muted);
  font-size: 12px;
}
.dialog-form small,
.dialog-copy,
.form-hint {
  color: var(--text-faint);
  font-size: 11px;
  line-height: 1.5;
}
.dialog-copy {
  color: var(--text-muted);
}
.native-field {
  width: 100%;
  height: 36px;
  padding: 0 10px;
  border: 1px solid var(--control-border);
  border-radius: 8px;
  background: var(--bg-surface);
  color: var(--text);
  font-size: 13px;
}
.native-field:focus {
  outline: none;
  border-color: var(--accent);
  box-shadow: 0 0 0 3px var(--accent-soft);
}
.form-error {
  padding: 8px 10px;
  border-radius: 8px;
  background: var(--tag-red-soft);
  color: var(--tag-red-text);
  font-size: 11.5px;
}
@media (max-width: 560px) {
  .task-board {
    padding: 13px 12px 11px;
  }
  .board-head {
    flex-wrap: wrap;
  }
  .unscheduled-row {
    align-items: flex-start;
    flex-direction: column;
    gap: 7px;
    padding: 10px 0;
  }
  .unscheduled-title {
    white-space: normal;
  }
}
</style>
