<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  Archive,
  ArchiveRestore,
  ArrowRight,
  BriefcaseBusiness,
  Bug,
  ClipboardList,
  FolderOpen,
  MoreHorizontal,
  Pencil,
  Plus,
  Sparkles,
  Table2,
  Trash2,
} from 'lucide-vue-next'
import { useProjectStore } from '@/entities/project/store'
import { workbenchApi, type Issue, type Requirement } from '@/entities/workbench/api'
import Dialog from '@/shared/ui/Dialog.vue'
import Input from '@/shared/ui/Input.vue'
import Button from '@/shared/ui/Button.vue'
import { useToastStore } from '@/shared/ui/toast-store'
import type { Project } from '@/entities/project/types'

const router = useRouter()
const projectStore = useProjectStore()
const toastStore = useToastStore()

const requirements = ref<Requirement[]>([])
const requirementTotal = ref(0)
const issues = ref<Issue[]>([])
const issueTotal = ref(0)
const loading = ref(true)
const loadError = ref('')
const showArchived = ref(false)

const createOpen = ref(false)
const newName = ref('')
const creating = ref(false)
const renameTarget = ref<Project | null>(null)
const renameValue = ref('')
const deleteTarget = ref<Project | null>(null)
const deleting = ref(false)
const saving = ref(false)
const menuOpenId = ref<string | null>(null)

const projectColors = ['var(--tag-teal-dot)', 'var(--tag-orange-dot)', 'var(--tag-green-dot)', 'var(--tag-blue-dot)']

function projectColor(project: Project): string {
  if (project.color) return `var(--tag-${project.color}-dot)`
  return projectColors[Number(project.id) % projectColors.length]!
}

const statusLabel: Record<Issue['status'], string> = {
  investigating: '排查中',
  review: '待跟进',
  resolved: '已解决',
}

async function load(): Promise<void> {
  loading.value = true
  loadError.value = ''
  try {
    await projectStore.load(true)
    const [reqPage, issuePage] = await Promise.all([
      workbenchApi.requirementsPage({ page: 1, size: 5 }),
      workbenchApi.issuesPage({ page: 1, size: 5 }),
    ])
    requirements.value = reqPage.records
    requirementTotal.value = reqPage.total
    issues.value = issuePage.records
    issueTotal.value = issuePage.total
  } catch {
    loadError.value = '工作数据加载失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

function onStewardChanged(): void {
  void load()
}

onMounted(() => {
  window.addEventListener('workbench:steward-changed', onStewardChanged)
  void load()
})

onBeforeUnmount(() => {
  window.removeEventListener('workbench:steward-changed', onStewardChanged)
})

function openProject(project: Project): void {
  void router.push(`/p/${project.id}`)
}

function openCreate(): void {
  newName.value = ''
  createOpen.value = true
}

async function confirmCreate(): Promise<void> {
  const name = newName.value.trim()
  if (!name || creating.value) return
  creating.value = true
  try {
    const project = await projectStore.create({ name })
    createOpen.value = false
    toastStore.success('项目已创建')
    openProject(project)
  } catch {
    // 统一错误提示
  } finally {
    creating.value = false
  }
}

function beginRename(project: Project): void {
  menuOpenId.value = null
  renameTarget.value = project
  renameValue.value = project.name
}

async function confirmRename(): Promise<void> {
  if (!renameTarget.value || !renameValue.value.trim() || saving.value) return
  saving.value = true
  try {
    await projectStore.update(renameTarget.value.id, { name: renameValue.value.trim() })
    toastStore.success('项目已重命名')
    renameTarget.value = null
  } catch {
    // 统一错误提示
  } finally {
    saving.value = false
  }
}

async function toggleArchive(project: Project): Promise<void> {
  menuOpenId.value = null
  try {
    await projectStore.toggleArchived(project.id)
    toastStore.success(project.archived ? '项目已取消归档' : '项目已归档')
  } catch {
    // 统一错误提示
  }
}

async function confirmDelete(): Promise<void> {
  if (!deleteTarget.value || deleting.value) return
  deleting.value = true
  try {
    const id = deleteTarget.value.id
    await projectStore.remove(id)
    deleteTarget.value = null
    toastStore.success('项目已删除')
    await load()
  } catch {
    // 统一错误提示
  } finally {
    deleting.value = false
  }
}

function displayDate(value: string): string {
  return value ? value.replace('T', ' ').slice(0, 10) : ''
}

const activeProjects = computed(() => projectStore.active)
const archivedProjects = computed(() => projectStore.archived)
const traceEntryPath = '/assistant'
</script>

<template>
  <div class="h-full overflow-y-auto">
    <div class="work-page anim-view">
      <header class="work-head">
        <div>
          <p class="eyebrow">WORK</p>
          <h1>工作</h1>
          <p class="sub">项目保留原有表格、看板与视图配置；需求与问题用独立分页列表维护。</p>
        </div>
        <div class="head-actions">
          <button class="v2-btn v2-btn-primary" @click="router.push(traceEntryPath)">
            <Sparkles :size="14" />排查助手
          </button>
          <button class="v2-btn v2-btn-primary" @click="openCreate"><Plus :size="14" />新建项目</button>
        </div>
      </header>

      <p v-if="loadError" class="work-alert" role="alert">
        {{ loadError }}
        <button @click="load">重试</button>
      </p>

      <section class="work-panel">
        <div class="panel-head">
          <div>
            <h2>项目</h2>
            <p>{{ activeProjects.length }} 个活跃项目 · 打开项目后可切换表格 / 看板 / 日历、分组、排序、筛选与字段</p>
          </div>
          <button
            v-if="archivedProjects.length"
            class="v2-quiet"
            @click="showArchived = !showArchived"
          >
            <Archive :size="14" />已归档 {{ archivedProjects.length }}
          </button>
        </div>

        <div v-if="loading && !projectStore.loaded" class="loading-rows">
          <div v-for="i in 3" :key="i" class="h-[54px] animate-pulse rounded-lg bg-[var(--bg-subtle)]" />
        </div>
        <div v-else-if="!activeProjects.length" class="empty-block">
          <span class="empty-icon"><BriefcaseBusiness :size="20" /></span>
          <h3>还没有项目</h3>
          <p>新建项目后即可使用表格、看板、视图配置与任务详情。</p>
          <button class="v2-btn v2-btn-primary" @click="openCreate"><Plus :size="14" />新建第一个项目</button>
        </div>
        <div v-else class="project-list">
          <article v-for="project in activeProjects" :key="project.id" class="project-row">
            <button class="project-main" @click="openProject(project)">
              <span class="project-dot" :style="{ background: projectColor(project) }" />
              <span class="min-w-0 flex-1">
                <span class="project-name">{{ project.name }}</span>
                <span class="project-meta">更新于 {{ displayDate(project.updatedAt) }}</span>
              </span>
            </button>
            <div class="project-actions">
              <button class="v2-btn" @click="openProject(project)">
                <Table2 :size="14" />打开表格 / 看板
              </button>
              <div class="relative">
                <button
                  class="v2-icon-btn"
                  :aria-label="`${project.name} 更多操作`"
                  :aria-expanded="menuOpenId === project.id"
                  @click="menuOpenId = menuOpenId === project.id ? null : project.id"
                >
                  <MoreHorizontal :size="16" />
                </button>
                <div v-if="menuOpenId === project.id" class="project-menu">
                  <button @click="beginRename(project)"><Pencil :size="14" />重命名</button>
                  <button @click="toggleArchive(project)"><Archive :size="14" />归档</button>
                  <button
                    class="danger"
                    @click="menuOpenId = null; deleteTarget = project"
                  >
                    <Trash2 :size="14" />删除
                  </button>
                </div>
              </div>
            </div>
          </article>
        </div>

        <div v-if="showArchived && archivedProjects.length" class="archived-list">
          <h3>已归档</h3>
          <article v-for="project in archivedProjects" :key="project.id" class="project-row muted">
            <button class="project-main" @click="openProject(project)">
              <span class="project-dot" :style="{ background: projectColor(project) }" />
              <span class="min-w-0 flex-1">
                <span class="project-name">{{ project.name }}</span>
                <span class="project-meta">已归档</span>
              </span>
            </button>
            <div class="project-actions">
              <button class="v2-btn" @click="toggleArchive(project)"><ArchiveRestore :size="14" />取消归档</button>
              <button
                class="v2-icon-btn"
                :aria-label="`删除 ${project.name}`"
                @click="deleteTarget = project"
              >
                <Trash2 :size="15" />
              </button>
            </div>
          </article>
        </div>
      </section>

      <div class="work-summary-grid">
        <section class="work-panel compact-panel">
          <div class="panel-head">
            <div>
              <h2>最近需求</h2>
              <p>共 {{ requirementTotal }} 条，点击进入只读详情或编辑。</p>
            </div>
            <button class="section-link" @click="router.push('/requirements')">全部 <ArrowRight :size="13" /></button>
          </div>
          <div v-if="requirements.length" class="mini-list">
            <button
              v-for="item in requirements"
              :key="item.taskId"
              class="mini-row"
              @click="router.push(`/requirements/${item.taskId}`)"
            >
              <span class="mini-icon"><ClipboardList :size="15" /></span>
              <span class="min-w-0 flex-1">
                <span class="mini-title">{{ item.title }}</span>
                <span class="mini-sub">{{ item.projectName }} · {{ item.statusName || '状态未设' }}</span>
              </span>
              <span class="mini-next">{{ item.nextStep || '补充下一步' }}</span>
            </button>
          </div>
          <div v-else class="empty-inline">
            <p>暂无需求记录。</p>
            <button class="v2-btn" @click="router.push('/requirements?new=1')"><Plus :size="14" />记录需求</button>
          </div>
        </section>

        <section class="work-panel compact-panel">
          <div class="panel-head">
            <div>
              <h2>最近问题</h2>
              <p>共 {{ issueTotal }} 条，问题列表保留筛选与分页。</p>
            </div>
            <button class="section-link" @click="router.push('/issues')">全部 <ArrowRight :size="13" /></button>
          </div>
          <div v-if="issues.length" class="mini-list">
            <button
              v-for="item in issues"
              :key="item.id"
              class="mini-row"
              @click="router.push(`/issues/${item.id}`)"
            >
              <span class="mini-icon"><Bug :size="15" /></span>
              <span class="min-w-0 flex-1">
                <span class="mini-title">{{ item.title }}</span>
                <span class="mini-sub">{{ item.systemName || '未分类系统' }} · {{ statusLabel[item.status] }}</span>
              </span>
              <span class="mini-next">{{ item.reviewAction || '继续排查' }}</span>
            </button>
          </div>
          <div v-else class="empty-inline">
            <p>暂无问题记录。</p>
            <button class="v2-btn" @click="router.push('/issues?new=1')"><Plus :size="14" />记录问题</button>
          </div>
        </section>
      </div>
    </div>

    <Dialog :open="createOpen" title="新建项目" @close="createOpen = false">
      <Input v-model="newName" placeholder="项目名称" @keydown.enter="confirmCreate" />
      <template #footer>
        <Button @click="createOpen = false">取消</Button>
        <Button variant="primary" :loading="creating" :disabled="!newName.trim()" @click="confirmCreate">创建</Button>
      </template>
    </Dialog>
    <Dialog :open="renameTarget !== null" title="重命名项目" @close="renameTarget = null">
      <Input v-model="renameValue" @keydown.enter="confirmRename" />
      <template #footer>
        <Button @click="renameTarget = null">取消</Button>
        <Button variant="primary" :loading="saving" :disabled="!renameValue.trim()" @click="confirmRename">保存</Button>
      </template>
    </Dialog>
    <Dialog :open="deleteTarget !== null" title="删除项目" @close="deleteTarget = null">
      <p class="text-[13px] leading-relaxed text-[var(--text-muted)]">
        确定删除「{{ deleteTarget?.name }}」？其中的任务也会被删除，此操作不可撤销。
      </p>
      <template #footer>
        <Button @click="deleteTarget = null">取消</Button>
        <Button variant="danger" :loading="deleting" @click="confirmDelete">删除</Button>
      </template>
    </Dialog>
  </div>
</template>

<style scoped>
.work-page {
  width: 100%;
  max-width: 1180px;
  margin-inline: auto;
  padding: 28px clamp(18px, 3vw, 40px) 60px;
}
.work-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 18px;
}
.eyebrow {
  color: var(--text-faint);
  font-size: 10.5px;
  font-weight: 700;
  letter-spacing: 0.12em;
}
.work-head h1 {
  margin-top: 2px;
  font-family: 'Iowan Old Style', 'Songti SC', 'STSong', 'Noto Serif CJK SC', serif;
  font-size: 29px;
  font-weight: 650;
  letter-spacing: -0.015em;
  color: var(--text-strong);
}
.sub {
  margin-top: 5px;
  color: var(--text-muted);
  font-size: 12.5px;
}
.head-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.v2-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  min-height: 34px;
  padding: 0 12px;
  border: 1px solid var(--border);
  border-radius: 9px;
  background: var(--bg-surface);
  color: var(--text);
  font-size: 12.5px;
  font-weight: 600;
  white-space: nowrap;
}
.v2-btn:hover {
  border-color: var(--border-strong);
  color: var(--text-strong);
}
.v2-btn-primary {
  border-color: var(--accent);
  background: var(--accent);
  color: var(--accent-contrast);
}
.v2-btn-primary:hover {
  border-color: var(--accent-hover);
  background: var(--accent-hover);
  color: var(--accent-contrast);
}
.v2-quiet {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 5px 2px;
  color: var(--text-muted);
  font-size: 12px;
}
.v2-quiet:hover {
  color: var(--accent);
}
.work-alert {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 16px;
  padding: 10px 12px;
  border-radius: 9px;
  background: var(--tag-red-soft);
  color: var(--tag-red-text);
  font-size: 12px;
}
.work-alert button {
  font-weight: 600;
  text-decoration: underline;
}
.work-panel {
  margin-top: 20px;
  padding: 18px 20px;
  border: 1px solid var(--border);
  border-radius: 15px;
  background: var(--bg-surface);
  box-shadow: var(--shadow-soft);
}
.panel-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 14px;
  margin-bottom: 10px;
}
.panel-head h2 {
  font-size: 15px;
  font-weight: 650;
  color: var(--text-strong);
}
.panel-head p {
  margin-top: 2px;
  color: var(--text-muted);
  font-size: 11.5px;
}
.project-list,
.archived-list {
  border-top: 1px solid var(--border);
}
.project-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  padding: 11px 0;
  border-bottom: 1px solid var(--border);
}
.project-row.muted {
  opacity: 0.82;
}
.project-main {
  display: flex;
  min-width: 0;
  flex: 1;
  align-items: center;
  gap: 10px;
  text-align: left;
}
.project-dot {
  width: 8px;
  height: 8px;
  flex: none;
  border-radius: 999px;
}
.project-name {
  display: block;
  overflow: hidden;
  color: var(--text-strong);
  font-size: 13.5px;
  font-weight: 650;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.project-main:hover .project-name {
  color: var(--accent);
}
.project-meta {
  display: block;
  margin-top: 2px;
  color: var(--text-faint);
  font-size: 10.5px;
}
.project-actions {
  display: flex;
  flex: none;
  align-items: center;
  gap: 4px;
}
.v2-icon-btn {
  display: grid;
  place-items: center;
  width: 32px;
  height: 32px;
  border-radius: 8px;
  color: var(--text-muted);
}
.v2-icon-btn:hover {
  background: var(--bg-hover);
  color: var(--text-strong);
}
.project-menu {
  position: absolute;
  z-index: 20;
  top: 36px;
  right: 0;
  min-width: 124px;
  padding: 5px;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: var(--bg-surface);
  box-shadow: var(--shadow-pop);
}
.project-menu button {
  display: flex;
  width: 100%;
  align-items: center;
  gap: 8px;
  padding: 7px 9px;
  border-radius: 7px;
  color: var(--text);
  font-size: 12px;
  text-align: left;
}
.project-menu button:hover {
  background: var(--bg-subtle);
}
.project-menu button.danger {
  color: var(--danger);
}
.archived-list {
  margin-top: 16px;
  padding-top: 12px;
  border-top: 1px dashed var(--border);
}
.archived-list h3 {
  margin-bottom: 2px;
  color: var(--text-muted);
  font-size: 12px;
  font-weight: 650;
}
.empty-block {
  display: grid;
  justify-items: center;
  gap: 8px;
  padding: 36px 12px 28px;
  border-top: 1px solid var(--border);
  text-align: center;
}
.empty-icon {
  display: grid;
  place-items: center;
  width: 44px;
  height: 44px;
  border-radius: 12px;
  background: var(--bg-subtle);
  color: var(--text-muted);
}
.empty-block h3 {
  color: var(--text-strong);
  font-size: 15px;
  font-weight: 650;
}
.empty-block p {
  max-width: 44ch;
  color: var(--text-muted);
  font-size: 12.5px;
}
.loading-rows {
  display: grid;
  gap: 8px;
  padding-top: 8px;
  border-top: 1px solid var(--border);
}
.work-summary-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 20px;
}
.compact-panel {
  min-width: 0;
}
.section-link {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  color: var(--text-muted);
  font-size: 11.5px;
  white-space: nowrap;
}
.section-link:hover {
  color: var(--accent);
}
.mini-list {
  border-top: 1px solid var(--border);
}
.mini-row {
  display: flex;
  width: 100%;
  align-items: flex-start;
  gap: 9px;
  padding: 10px 0;
  border-bottom: 1px solid var(--border);
  text-align: left;
}
.mini-icon {
  display: grid;
  place-items: center;
  width: 27px;
  height: 27px;
  flex: none;
  border-radius: 8px;
  background: var(--bg-subtle);
  color: var(--text-muted);
}
.mini-title {
  display: block;
  overflow: hidden;
  color: var(--text-strong);
  font-size: 12.5px;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.mini-row:hover .mini-title {
  color: var(--accent);
}
.mini-sub {
  display: block;
  margin-top: 2px;
  color: var(--text-faint);
  font-size: 10.5px;
}
.mini-next {
  max-width: 42%;
  flex: none;
  overflow: hidden;
  color: var(--text-muted);
  font-size: 10.5px;
  line-height: 1.5;
  text-align: right;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.empty-inline {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 18px 0 4px;
  border-top: 1px solid var(--border);
  color: var(--text-muted);
  font-size: 12px;
}
@media (max-width: 820px) {
  .work-summary-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
@media (max-width: 640px) {
  .work-page {
    padding: 20px 14px 86px;
  }
  .work-head {
    align-items: flex-start;
    flex-direction: column;
  }
  .project-row {
    align-items: flex-start;
    flex-direction: column;
    gap: 8px;
  }
  .project-actions {
    width: 100%;
    justify-content: flex-end;
  }
  .mini-next {
    display: none;
  }
  .panel-head {
    flex-direction: column;
    gap: 4px;
  }
}
</style>
