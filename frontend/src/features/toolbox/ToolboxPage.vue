<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  ArrowRight,
  Blocks,
  BookMarked,
  Braces,
  ClipboardList,
  ExternalLink,
  Folder,
  Search,
  Sparkles,
  Wrench,
} from 'lucide-vue-next'
import { listCapabilities } from '@/entities/capability/api'
import type { Capability } from '@/entities/capability/types'
import { useProjectStore } from '@/entities/project/store'
import { taskApi } from '@/entities/task/api'
import { workbenchApi, type ResourceLink } from '@/entities/workbench/api'
import { isHttpLink } from '@/shared/lib/resource-value'
import Skeleton from '@/shared/ui/Skeleton.vue'

type TabKey = 'skill' | 'mcp' | 'project' | 'eval'

const route = useRoute()
const router = useRouter()
const projectStore = useProjectStore()

const activeTab = ref<TabKey>('skill')
const query = ref('')
const capabilities = ref<Capability[]>([])
const resources = ref<ResourceLink[]>([])
const taskCounts = ref<Record<string, number>>({})
const loading = ref(true)
const capabilityFailed = ref(false)
const resourceFailed = ref(false)
const projectLoading = ref(false)
let taskCountsLoaded = false

function tabFromQuery(): TabKey {
  const raw = typeof route.query.tab === 'string' ? route.query.tab : ''
  return raw === 'mcp' || raw === 'project' || raw === 'eval' ? raw : 'skill'
}

const skillCapabilities = computed(() =>
  capabilities.value.filter((item) => item.type === 'skill' || item.type === 'function'),
)
const mcpCapabilities = computed(() => capabilities.value.filter((item) => item.type === 'mcp'))
const evaluationResources = computed(() =>
  resources.value.filter((item) =>
    /评测|评估|eval/i.test(`${item.name} ${item.category || ''} ${item.tags || ''} ${item.description || ''}`),
  ),
)

const tabs = computed(() => [
  { key: 'skill' as const, label: 'Skill', sub: 'Skill / Function', count: skillCapabilities.value.length, icon: Sparkles },
  { key: 'mcp' as const, label: 'MCP', sub: 'MCP 能力', count: mcpCapabilities.value.length, icon: Blocks },
  { key: 'project' as const, label: '项目', sub: '项目摘要', count: projectStore.projects.length, icon: Folder },
  { key: 'eval' as const, label: '评测', sub: '既有入口', count: evaluationResources.value.length, icon: ClipboardList },
])

function matches(text: string): boolean {
  const term = query.value.trim().toLowerCase()
  if (!term) return true
  return text.toLowerCase().includes(term)
}

const filteredCapabilities = computed(() => {
  const source = activeTab.value === 'mcp' ? mcpCapabilities.value : skillCapabilities.value
  return source.filter((item) =>
    matches(`${item.name} ${item.summary} ${item.tags.join(' ')} ${item.status}`),
  )
})

const filteredProjects = computed(() =>
  projectStore.projects.filter((project) => matches(project.name)),
)

const filteredEvaluations = computed(() =>
  evaluationResources.value.filter((item) =>
    matches(`${item.name} ${item.category || ''} ${item.tags || ''} ${item.description || ''}`),
  ),
)

function setTab(tab: TabKey): void {
  activeTab.value = tab
  query.value = ''
  void router.replace({ path: '/toolbox', query: { tab } })
  if (tab === 'project') void loadTaskCounts()
}

async function loadTaskCounts(): Promise<void> {
  if (taskCountsLoaded || projectLoading.value) return
  projectLoading.value = true
  try {
    const entries = await Promise.all(
      projectStore.projects.map(async (project) => {
        try {
          const tasks = await taskApi.list(project.id)
          return [project.id, tasks.length] as const
        } catch {
          return [project.id, -1] as const
        }
      }),
    )
    taskCounts.value = Object.fromEntries(entries.filter(([, count]) => count >= 0))
    taskCountsLoaded = true
  } finally {
    projectLoading.value = false
  }
}

async function load(): Promise<void> {
  loading.value = true
  capabilityFailed.value = false
  resourceFailed.value = false
  const [capResult, resourceResult, projectResult] = await Promise.allSettled([
    listCapabilities(),
    workbenchApi.resources(),
    projectStore.load(true),
  ])
  if (capResult.status === 'fulfilled') capabilities.value = capResult.value
  else capabilityFailed.value = true
  if (resourceResult.status === 'fulfilled') resources.value = resourceResult.value
  else resourceFailed.value = true
  if (projectResult.status === 'rejected') projectStore.projects.length = 0
  loading.value = false
  if (activeTab.value === 'project') void loadTaskCounts()
}

function openCapability(item: Capability): void {
  void router.push({ path: '/capabilities', query: { capabilityId: item.id } })
}

function openSource(item: Capability): void {
  if (isHttpLink(item.sourceUrl)) window.open(item.sourceUrl.trim(), '_blank', 'noopener,noreferrer')
  else openCapability(item)
}

function openEvaluation(item: ResourceLink): void {
  if (isHttpLink(item.url)) window.open(item.url.trim(), '_blank', 'noopener,noreferrer')
  else void router.push('/resources')
}

const statusLabels: Record<string, string> = {
  inbox: '待整理',
  trying: '试用中',
  using: '常用',
  archived: '归档',
}

watch(
  () => route.query.tab,
  () => {
    activeTab.value = tabFromQuery()
    if (activeTab.value === 'project') void loadTaskCounts()
  },
)

onMounted(async () => {
  activeTab.value = tabFromQuery()
  await load()
})
</script>

<template>
  <div class="h-full overflow-y-auto">
    <div class="toolbox-page anim-view">
      <header class="toolbox-head">
        <div>
          <p class="eyebrow">AI TOOLBOX</p>
          <h1>AI 工具箱</h1>
          <p class="sub">复用能力库、项目与既有资源，只做分组查找和跳转，不复制专业系统。</p>
        </div>
        <button class="v2-btn" @click="router.push('/capabilities')"><Wrench :size="14" />打开完整能力库</button>
      </header>

      <section class="tool-tabs" aria-label="工具箱分组">
        <button
          v-for="tab in tabs"
          :key="tab.key"
          class="tool-tab"
          :class="{ active: activeTab === tab.key }"
          :aria-pressed="activeTab === tab.key"
          @click="setTab(tab.key)"
        >
          <span class="tab-icon"><component :is="tab.icon" :size="16" /></span>
          <span class="min-w-0 text-left">
            <span class="block text-[13px] font-semibold">{{ tab.label }}</span>
            <span class="block text-[10.5px] opacity-70">{{ tab.sub }}</span>
          </span>
          <span class="tab-count">{{ loading ? '—' : tab.count }}</span>
        </button>
      </section>

      <div class="toolbar">
        <Search :size="15" class="text-[var(--text-faint)]" />
        <input
          v-model="query"
          :aria-label="`搜索${tabs.find((tab) => tab.key === activeTab)?.label || ''}`"
          :placeholder="
            activeTab === 'project'
              ? '搜索项目名称'
              : activeTab === 'eval'
                ? '搜索评测入口或报告摘要'
                : '搜索名称、用途、标签或状态'
          "
        />
        <span class="text-[11px] text-[var(--text-faint)]">
          {{
            activeTab === 'project'
              ? filteredProjects.length
              : activeTab === 'eval'
                ? filteredEvaluations.length
                : filteredCapabilities.length
          }}
          项
        </span>
      </div>

      <section v-if="(activeTab === 'skill' || activeTab === 'mcp')" class="tool-panel">
        <div v-if="loading" class="space-y-3 p-1">
          <Skeleton v-for="i in 4" :key="i" :width="i % 2 ? '72%' : '90%'" height="20px" />
        </div>
        <p v-else-if="capabilityFailed" class="inline-alert" role="alert">
          能力库加载失败，请稍后重试。<button @click="load">重试</button>
        </p>
        <div v-else-if="filteredCapabilities.length" class="capability-list">
          <article v-for="item in filteredCapabilities" :key="item.id" class="capability-row">
            <span class="capability-icon">
              <Braces v-if="item.type === 'function'" :size="16" />
              <Sparkles v-else :size="16" />
            </span>
            <button class="capability-main" @click="openCapability(item)">
              <span class="capability-title-line">
                <span class="capability-name">{{ item.name }}</span>
                <span class="type-tag">{{ item.type === 'function' ? 'Function' : 'Skill' }}</span>
                <span class="status-tag">{{ statusLabels[item.status] || item.status }}</span>
              </span>
              <span class="capability-summary">{{ item.summary || item.description || '尚未填写公开描述' }}</span>
              <span v-if="item.tags.length" class="capability-tags">{{ item.tags.map((tag) => `#${tag}`).join(' ') }}</span>
            </button>
            <button class="row-action" @click="openCapability(item)">能力库详情 <ArrowRight :size="13" /></button>
            <button v-if="isHttpLink(item.sourceUrl)" class="row-icon" title="打开来源链接" aria-label="打开来源链接" @click="openSource(item)">
              <ExternalLink :size="15" />
            </button>
          </article>
        </div>
        <div v-else class="empty-inline">
          <span class="empty-icon"><Blocks :size="20" /></span>
          <h3>{{ query ? '没有匹配的能力' : activeTab === 'mcp' ? '还没有记录 MCP' : '还没有记录 Skill 或 Function' }}</h3>
          <p v-if="query">换一个关键词，或在能力库中查看全部。</p>
          <p v-else>在能力库中新建或导入后，可按公开摘要在这里分组查找。</p>
          <button class="v2-btn" @click="query ? (query = '') : router.push('/capabilities')">
            {{ query ? '清除搜索' : '去能力库添加' }}
          </button>
        </div>
      </section>

      <section v-else-if="activeTab === 'project'" class="tool-panel">
        <div v-if="loading" class="space-y-3 p-1">
          <Skeleton v-for="i in 4" :key="i" :width="i % 2 ? '68%' : '88%'" height="20px" />
        </div>
        <div v-else-if="filteredProjects.length" class="capability-list">
          <article v-for="project in filteredProjects" :key="project.id" class="capability-row">
            <span class="capability-icon"><Folder :size="16" /></span>
            <button class="capability-main" @click="router.push(`/p/${project.id}`)">
              <span class="capability-title-line">
                <span class="capability-name">{{ project.name }}</span>
                <span v-if="project.archived" class="status-tag">已归档</span>
              </span>
              <span class="capability-summary">
                {{
                  taskCounts[project.id] != null
                    ? `${taskCounts[project.id]} 个任务 · 更新于 ${project.updatedAt.replace('T', ' ').slice(0, 10)}`
                    : projectLoading
                      ? '正在读取项目摘要…'
                      : `更新于 ${project.updatedAt.replace('T', ' ').slice(0, 10)}`
                }}
              </span>
            </button>
            <button class="row-action" @click="router.push(`/p/${project.id}`)">打开项目 <ArrowRight :size="13" /></button>
          </article>
        </div>
        <div v-else class="empty-inline">
          <span class="empty-icon"><Folder :size="20" /></span>
          <h3>{{ query ? '没有匹配的项目' : '还没有项目' }}</h3>
          <p>{{ query ? '换一个项目名称关键词。' : '去工作页创建项目后再查看摘要。' }}</p>
          <button class="v2-btn" @click="query ? (query = '') : router.push('/work')">
            {{ query ? '清除搜索' : '去工作页' }}
          </button>
        </div>
      </section>

      <section v-else class="tool-panel">
        <div v-if="loading" class="space-y-3 p-1">
          <Skeleton v-for="i in 3" :key="i" :width="i % 2 ? '66%' : '86%'" height="20px" />
        </div>
        <p v-else-if="resourceFailed" class="inline-alert" role="alert">
          评测入口资源加载失败，请稍后重试。<button @click="load">重试</button>
        </p>
        <div v-else-if="filteredEvaluations.length" class="capability-list">
          <article v-for="item in filteredEvaluations" :key="item.id" class="capability-row">
            <span class="capability-icon"><BookMarked :size="16" /></span>
            <button class="capability-main" @click="openEvaluation(item)">
              <span class="capability-title-line">
                <span class="capability-name">{{ item.name }}</span>
                <span class="type-tag">{{ isHttpLink(item.url) ? '入口链接' : '摘要文本' }}</span>
              </span>
              <span class="capability-summary">{{ item.description || item.url }}</span>
              <span v-if="item.category || item.tags" class="capability-tags">
                {{ [item.category, item.tags].filter(Boolean).join(' · ') }}
              </span>
            </button>
            <button class="row-action" @click="openEvaluation(item)">
              {{ isHttpLink(item.url) ? '打开入口' : '到资源页' }} <ArrowRight :size="13" />
            </button>
          </article>
        </div>
        <div v-else class="empty-inline eval-empty">
          <span class="empty-icon"><ClipboardList :size="20" /></span>
          <h3>{{ query ? '没有匹配的评测入口' : '暂无评测入口或报告摘要' }}</h3>
          <p>本页不另造评测平台。现有评测仍由你自己的评测项目或工具承载；可把既有入口/报告摘要保存为带“评测”分类的云端资源。</p>
          <button class="v2-btn" @click="query ? (query = '') : router.push('/resources')">
            {{ query ? '清除搜索' : '去资源页添加评测入口' }}
          </button>
        </div>
      </section>

      <p class="tool-footnote">
        <BookMarked :size="13" />
        只读取公开描述与当前用户有权访问的记录；不扫描未授权目录，不保存密钥，不自动安装或调用外部工具。
      </p>
    </div>
  </div>
</template>

<style scoped>
.toolbox-page {
  width: 100%;
  max-width: 1140px;
  margin-inline: auto;
  padding: 28px clamp(18px, 3vw, 40px) 60px;
}
.toolbox-head {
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
.toolbox-head h1 {
  margin-top: 2px;
  font-family: 'Iowan Old Style', 'Songti SC', 'STSong', 'Noto Serif CJK SC', serif;
  font-size: 29px;
  font-weight: 650;
  color: var(--text-strong);
}
.sub {
  margin-top: 5px;
  color: var(--text-muted);
  font-size: 12.5px;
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
.tool-tabs {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 10px;
  margin-top: 22px;
}
.tool-tab {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
  padding: 11px 12px;
  border: 1px solid var(--border);
  border-radius: 12px;
  background: var(--bg-surface);
  color: var(--text-muted);
  text-align: left;
  transition: border-color 140ms ease, background-color 140ms ease, color 140ms ease;
}
.tool-tab:hover {
  border-color: var(--border-strong);
  color: var(--text);
}
.tool-tab.active {
  border-color: var(--accent);
  background: var(--accent-soft);
  color: var(--accent);
}
.tab-icon {
  display: grid;
  place-items: center;
  width: 30px;
  height: 30px;
  flex: none;
  border-radius: 8px;
  background: var(--bg-subtle);
  color: var(--text-muted);
}
.tool-tab.active .tab-icon {
  background: var(--bg-surface);
  color: var(--accent);
}
.tab-count {
  margin-left: auto;
  color: var(--text-faint);
  font-family: var(--font-mono);
  font-size: 11px;
}
.tool-tab.active .tab-count {
  color: var(--accent);
}
.toolbar {
  display: flex;
  align-items: center;
  gap: 9px;
  margin-top: 16px;
  padding: 8px 12px;
  border: 1px solid var(--border);
  border-radius: 11px;
  background: var(--bg-surface);
}
.toolbar input {
  height: 28px;
  min-width: 0;
  flex: 1;
  border: 0;
  background: transparent;
  color: var(--text-strong);
  font-size: 13px;
  outline: none;
}
.tool-panel {
  margin-top: 14px;
  border: 1px solid var(--border);
  border-radius: 15px;
  background: var(--bg-surface);
  box-shadow: var(--shadow-soft);
  overflow: hidden;
}
.space-y-3 {
  padding: 18px;
}
.capability-list {
  display: grid;
}
.capability-row {
  display: flex;
  align-items: flex-start;
  gap: 11px;
  padding: 14px 16px;
  border-bottom: 1px solid var(--border);
}
.capability-row:last-child {
  border-bottom: 0;
}
.capability-icon {
  display: grid;
  place-items: center;
  width: 32px;
  height: 32px;
  flex: none;
  border-radius: 9px;
  background: var(--bg-subtle);
  color: var(--text-muted);
}
.capability-main {
  min-width: 0;
  flex: 1;
  text-align: left;
}
.capability-title-line {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
}
.capability-name {
  color: var(--text-strong);
  font-size: 13.5px;
  font-weight: 650;
}
.capability-main:hover .capability-name {
  color: var(--accent);
}
.type-tag,
.status-tag {
  display: inline-flex;
  align-items: center;
  height: 20px;
  padding: 0 6px;
  border: 1px solid var(--border);
  border-radius: 6px;
  color: var(--text-muted);
  font-size: 10px;
  font-weight: 600;
  white-space: nowrap;
}
.type-tag {
  border-color: var(--accent-soft);
  background: var(--accent-soft);
  color: var(--accent);
}
.capability-summary {
  display: block;
  margin-top: 4px;
  color: var(--text-muted);
  font-size: 12px;
  line-height: 1.55;
}
.capability-tags {
  display: block;
  margin-top: 4px;
  color: var(--text-faint);
  font-size: 10.5px;
}
.row-action {
  display: inline-flex;
  flex: none;
  align-items: center;
  gap: 3px;
  margin-top: 4px;
  color: var(--accent);
  font-size: 11.5px;
  font-weight: 600;
  white-space: nowrap;
}
.row-action:hover {
  text-decoration: underline;
}
.row-icon {
  display: grid;
  place-items: center;
  width: 28px;
  height: 28px;
  flex: none;
  border-radius: 7px;
  color: var(--text-muted);
}
.row-icon:hover {
  background: var(--bg-subtle);
  color: var(--accent);
}
.empty-inline {
  display: grid;
  justify-items: center;
  gap: 7px;
  padding: 40px 18px 34px;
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
.empty-inline h3 {
  color: var(--text-strong);
  font-size: 14.5px;
  font-weight: 650;
}
.empty-inline p {
  max-width: 52ch;
  color: var(--text-muted);
  font-size: 12px;
  line-height: 1.6;
}
.empty-inline .v2-btn {
  margin-top: 5px;
}
.inline-alert {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 16px;
  color: var(--danger);
  font-size: 12px;
}
.inline-alert button {
  font-weight: 600;
  text-decoration: underline;
}
.tool-footnote {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  margin-top: 13px;
  padding: 0 3px;
  color: var(--text-faint);
  font-size: 11px;
  line-height: 1.5;
}
.tool-footnote svg {
  flex: none;
  margin-top: 2px;
}
@media (max-width: 800px) {
  .tool-tabs {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@media (max-width: 640px) {
  .toolbox-page {
    padding: 20px 14px 86px;
  }
  .toolbox-head {
    align-items: flex-start;
    flex-direction: column;
  }
  .capability-row {
    flex-wrap: wrap;
  }
  .row-action {
    margin-left: 43px;
  }
}
</style>
