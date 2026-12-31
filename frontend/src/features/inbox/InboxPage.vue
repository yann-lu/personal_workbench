<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { CalendarDays, CornerDownRight, Pencil, Trash2 } from 'lucide-vue-next'
import { useInboxStore } from '@/entities/inbox/store'
import { useProjectStore } from '@/entities/project/store'
import { updateStandaloneTask } from '@/entities/today/api'
import { useToastStore } from '@/shared/ui/toast-store'
import EmptyState from '@/shared/ui/EmptyState.vue'
import Input from '@/shared/ui/Input.vue'
import Dropdown from '@/shared/ui/Dropdown.vue'
import Dialog from '@/shared/ui/Dialog.vue'
import Button from '@/shared/ui/Button.vue'
import type { InboxItem } from '@/entities/inbox/types'
import type { Project } from '@/entities/project/types'
import type { TagColor } from '@/shared/types'

const inboxStore = useInboxStore()
const projectStore = useProjectStore()
const toastStore = useToastStore()

/* ---------- 列表加载 ---------- */
const loading = ref(false)
const loadFailed = ref(false)

async function load(): Promise<void> {
  loadFailed.value = false
  loading.value = true
  try {
    await inboxStore.fetch(true)
  } catch {
    loadFailed.value = true
  } finally {
    loading.value = false
  }
}

/* ---------- 捕获：回车 / 失焦提交，空值忽略；成功清空，失败保留草稿 ---------- */
const draft = ref('')
const capturing = ref(false)

async function capture(): Promise<void> {
  const title = draft.value.trim()
  if (!title || capturing.value) return
  capturing.value = true
  try {
    await inboxStore.capture(title)
    draft.value = ''
  } catch {
    toastStore.error('没记上，请稍后重试')
  } finally {
    capturing.value = false
  }
}

/* ---------- 转为任务：下拉选项目（数据源 = 未归档项目） ---------- */
const convertOpenId = ref<string | null>(null)

async function onConvert(item: InboxItem, projectId: string): Promise<void> {
  convertOpenId.value = null
  try {
    await inboxStore.convert(item.id, projectId)
    toastStore.success('已转为任务')
  } catch {
    toastStore.error('转换失败，请稍后重试')
  }
}

/* ---------- 重命名：Dialog 简单方案（与侧栏项目重命名同构） ---------- */
const renameTarget = ref<InboxItem | null>(null)
const renameValue = ref('')

function openRename(item: InboxItem): void {
  renameTarget.value = item
  renameValue.value = item.title
}

async function confirmRename(): Promise<void> {
  const target = renameTarget.value
  const title = renameValue.value.trim()
  if (target && title && title !== target.title) {
    try {
      await inboxStore.rename(target.id, title)
    } catch {
      toastStore.error('重命名失败，请稍后重试')
    }
  }
  renameTarget.value = null
}

/* ---------- 弃置：直接删（后端逻辑删） ---------- */
async function onDiscard(item: InboxItem): Promise<void> {
  try {
    await inboxStore.remove(item.id)
    toastStore.success('已弃置')
  } catch {
    toastStore.error('删除失败，请稍后重试')
  }
}

function localDate(date: Date): string {
  const y = date.getFullYear()
  const m = String(date.getMonth() + 1).padStart(2, '0')
  const d = String(date.getDate()).padStart(2, '0')
  return `${y}-${m}-${d}`
}

async function scheduleToday(item: InboxItem): Promise<void> {
  try {
    await updateStandaloneTask(item.id, {
      title: item.title,
      scheduledDate: localDate(new Date()),
      category: null,
    })
    await inboxStore.fetch(true)
    toastStore.success('已安排为今天的独立任务')
  } catch {
    toastStore.error('安排失败，记录仍在收件箱中')
  }
}

/* ---------- 项目色点：参照 Sidebar 的 projectSwatch（--tag-*-dot） ---------- */
const projectColors: TagColor[] = ['gray', 'red', 'orange', 'amber', 'green', 'teal', 'blue', 'purple']

function projectSwatch(project: Project): string {
  if (project.color) return `var(--tag-${project.color}-dot)`
  return `var(--tag-${projectColors[Number(project.id) % projectColors.length]}-dot)`
}

onMounted(() => {
  void load()
  // 「转为任务」下拉依赖项目列表；load 有缓存，首页已加载过则不再请求
  projectStore.load().catch(() => {})
})
</script>

<template>
  <div class="h-full overflow-y-auto">
    <div class="page anim-view">
      <header class="mb-5 flex items-baseline gap-3">
        <h1 class="text-[22px] font-bold tracking-tight text-[var(--text-strong)]">收件箱</h1>
        <p class="text-[12.5px] text-[var(--text-muted)]">
          {{ inboxStore.count > 0 ? `${inboxStore.count} 条待整理` : '已清空' }}
        </p>
      </header>

      <div class="panel flex items-center gap-3">
        <Input
          v-model="draft" class="min-w-0 flex-1"
          placeholder="记一条，回车收进收件箱"
          @keydown.enter="capture"
          @blur="capture"
        />
        <Button variant="primary" :disabled="!draft.trim() || capturing" @mousedown.prevent @click="capture">收进来</Button>
      </div>

      <!-- 加载失败 -->
      <div v-if="loadFailed" class="mt-4">
        <EmptyState title="收件箱加载失败" hint="请检查网络后重试。" cta="重试" @action="load()" />
      </div>

      <!-- 首次加载骨架 -->
      <div v-else-if="loading && !inboxStore.loaded" class="mt-4" aria-hidden="true">
        <div v-for="i in 3" :key="i" class="h-11 animate-pulse border-b border-[var(--border)]" />
      </div>

      <!-- 条目列表：发丝线分行，行内操作悬停出现 -->
      <template v-else-if="inboxStore.items.length > 0">
        <div class="panel mt-5 divide-y divide-line">
        <div
          v-for="item in inboxStore.items"
          :key="item.id"
          class="group relative -mx-2 flex items-center rounded-[8px] transition-colors duration-[var(--dur-micro)] hover:bg-[var(--bg-hover)]"
        >
          <span class="min-w-0 flex-1 truncate px-2 py-2.5 text-[13.5px] text-[var(--text)]">{{ item.title }}</span>

          <!-- hover 出现的行内操作 -->
          <div
            class="flex shrink-0 items-center gap-0.5 pr-1 opacity-80 transition-opacity duration-[var(--dur-micro)] group-hover:opacity-100 group-focus-within:opacity-100"
            :class="convertOpenId === item.id || renameTarget?.id === item.id ? 'opacity-100' : ''"
          >
            <button
              class="flex h-7 items-center gap-1 rounded-[8px] px-2 text-[12px] text-[var(--text-muted)] transition-colors hover:bg-[var(--bg-subtle)] hover:text-[var(--text)]"
              @click.stop="scheduleToday(item)"
            >
              <CalendarDays :size="13" />
              安排今天
            </button>
            <Dropdown
              :open="convertOpenId === item.id"
              placement="bottom-end"
              :width="200"
              @close="convertOpenId = null"
            >
              <template #trigger>
                <button
                  class="flex h-7 items-center gap-1 rounded-[8px] px-2 text-[12px] text-[var(--text-muted)] transition-colors hover:bg-[var(--bg-subtle)] hover:text-[var(--text)]"
                  @click.stop="convertOpenId = convertOpenId === item.id ? null : item.id"
                >
                  <CornerDownRight :size="13" />
                  转为任务
                </button>
              </template>
              <div class="p-1">
                <p class="px-2.5 pb-1 pt-1 text-[11px] text-[var(--text-faint)]">转到哪个项目</p>
                <button
                  v-for="project in projectStore.active"
                  :key="project.id"
                  class="flex h-8 w-full items-center gap-2 rounded-[8px] px-2.5 text-left text-[13px] text-[var(--text)] transition-colors hover:bg-[var(--bg-hover)]"
                  @click="onConvert(item, project.id)"
                >
                  <span class="h-2 w-2 shrink-0 rounded-full" :style="{ background: projectSwatch(project) }" />
                  <span class="truncate">{{ project.name }}</span>
                </button>
                <p v-if="projectStore.active.length === 0" class="px-2.5 py-2 text-[12px] text-[var(--text-faint)]">
                  暂无项目，先在侧栏新建一个
                </p>
              </div>
            </Dropdown>
            <button
              class="rounded-[8px] p-1.5 text-[var(--text-muted)] transition-colors hover:bg-[var(--bg-subtle)] hover:text-[var(--text)]"
              title="重命名"
              aria-label="重命名"
              @click="openRename(item)"
            >
              <Pencil :size="13" />
            </button>
            <button
              class="rounded-[8px] p-1.5 text-[var(--text-muted)] transition-colors hover:bg-[var(--danger)]/10 hover:text-[var(--danger)]"
              title="弃置"
              aria-label="弃置"
              @click="onDiscard(item)"
            >
              <Trash2 :size="13" />
            </button>
          </div>
        </div>
        </div>
      </template>
      <EmptyState v-else class="mt-5" title="收件箱已清空" hint="先记下临时想法，之后可以转为任意项目的任务。" />
    </div>

    <!-- 重命名弹窗 -->
    <Dialog :open="renameTarget !== null" title="重命名" @close="renameTarget = null">
      <Input v-model="renameValue" @keydown.enter="confirmRename" />
      <template #footer>
        <Button @click="renameTarget = null">取消</Button>
        <Button variant="primary" :disabled="!renameValue.trim()" @click="confirmRename">保存</Button>
      </template>
    </Dialog>
  </div>
</template>
