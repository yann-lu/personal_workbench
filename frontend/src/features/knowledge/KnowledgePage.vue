<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  ArrowLeft,
  ArrowRight,
  BookOpen,
  Clipboard,
  ExternalLink,
  FileText,
  FolderLock,
  Search,
} from 'lucide-vue-next'
import { workbenchApi, type ResourceLink } from '@/entities/workbench/api'
import { getDesktopBridge, type LocalHit } from '@/shared/lib/desktop'
import { isHttpLink, isSensitiveResource, maskResourceValue } from '@/shared/lib/resource-value'
import Skeleton from '@/shared/ui/Skeleton.vue'
import { useToastStore } from '@/shared/ui/toast-store'

const route = useRoute()
const router = useRouter()
const bridge = getDesktopBridge()
const toastStore = useToastStore()

const query = ref('')
const localRecent = ref<LocalHit[]>([])
const localLoading = ref(Boolean(bridge))
const localFailed = ref(false)
const localUnavailableReason = ref('')
const resources = ref<ResourceLink[]>([])
const resourceLoading = ref(false)
const resourceFailed = ref(false)

const legacyResources = computed(() => route.query.view === 'resources')

async function loadLocal(): Promise<void> {
  if (!bridge) {
    localLoading.value = false
    localUnavailableReason.value =
      '本地 Markdown 仅在 Mac 桌面端可读取授权目录，网页端无法访问或上传本机文件。'
    return
  }
  localLoading.value = true
  localFailed.value = false
  try {
    localRecent.value = await bridge.localRecent()
  } catch {
    localFailed.value = true
    localUnavailableReason.value = '本地索引不可用，请检查可信来源与目录授权。'
  } finally {
    localLoading.value = false
  }
}

async function loadLegacyResources(): Promise<void> {
  if (!legacyResources.value) return
  resourceLoading.value = true
  resourceFailed.value = false
  try {
    resources.value = await workbenchApi.resources()
  } catch {
    resourceFailed.value = true
  } finally {
    resourceLoading.value = false
  }
}

function submitSearch(): void {
  const term = query.value.trim()
  void router.push({ path: '/search', query: term ? { q: term } : {} })
}

function openResource(item: ResourceLink): void {
  if (isHttpLink(item.url)) {
    window.open(item.url.trim(), '_blank', 'noopener,noreferrer')
  }
}

async function copyResource(item: ResourceLink): Promise<void> {
  try {
    await navigator.clipboard.writeText(item.url)
    toastStore.success(`已复制「${item.name}」`)
  } catch {
    toastStore.error('复制失败，请稍后重试')
  }
}

function openNote(item: LocalHit): void {
  void router.push({ path: '/local-library', query: { note: item.id, from: '/knowledge' } })
}

function displayResourceValue(item: ResourceLink): string {
  if (isHttpLink(item.url)) return item.url
  return isSensitiveResource(item) ? maskResourceValue(item.url) : item.url
}

watch(legacyResources, () => {
  void loadLegacyResources()
})

onMounted(() => {
  void loadLocal()
  void loadLegacyResources()
})
</script>

<template>
  <div class="h-full overflow-y-auto">
    <div class="knowledge-page anim-view">
      <header class="knowledge-head">
        <div>
          <p class="eyebrow"><BookOpen :size="14" />KNOWLEDGE</p>
          <h1>{{ legacyResources ? '历史资源' : '知识库' }}</h1>
          <p class="sub">
            {{
              legacyResources
                ? '旧入口兼容：已有资源仅保留只读浏览，不再提供管理或编辑。'
                : '检索并打开工作台记录与已授权笔记。'
            }}
          </p>
        </div>
        <button
          v-if="legacyResources"
          type="button"
          class="back-link"
          @click="router.replace({ path: '/knowledge' })"
        >
          <ArrowLeft :size="14" />返回知识库
        </button>
      </header>

      <form class="search-band" role="search" @submit.prevent="submitSearch">
        <Search :size="17" />
        <input
          v-model="query"
          aria-label="搜索知识库"
          placeholder="搜索问题、需求、任务、资源或已授权 Markdown"
        />
        <button type="submit">搜索<ArrowRight :size="14" /></button>
      </form>
      <div class="scope-note">
        <span><BookOpen :size="13" />工作台记录按需检索</span>
        <span><FolderLock :size="13" />本机 Markdown 只在桌面端授权目录内读取</span>
      </div>

      <template v-if="legacyResources">
        <section class="knowledge-panel legacy-panel">
          <div class="panel-head">
            <div>
              <h2>已保存资源（只读）</h2>
              <p>记录仍参与统一搜索；此处仅用于兼容旧链接和打开已有内容。</p>
            </div>
          </div>
          <div v-if="resourceLoading" class="space-y-3">
            <Skeleton v-for="i in 4" :key="i" :width="i % 2 ? '70%' : '88%'" height="18px" />
          </div>
          <p v-else-if="resourceFailed" class="inline-alert" role="alert">
            资源记录读取失败，请稍后重试。<button type="button" @click="loadLegacyResources">重试</button>
          </p>
          <div v-else-if="resources.length" class="resource-list">
            <article v-for="item in resources" :key="item.id" class="resource-row">
              <span class="resource-icon">
                <ExternalLink v-if="isHttpLink(item.url)" :size="15" />
                <Clipboard v-else :size="15" />
              </span>
              <div class="min-w-0 flex-1">
                <button
                  v-if="isHttpLink(item.url)"
                  type="button"
                  class="resource-name"
                  @click="openResource(item)"
                >
                  {{ item.name }}
                </button>
                <span v-else class="resource-name static">{{ item.name }}</span>
                <p v-if="item.description" class="resource-desc">{{ item.description }}</p>
                <p class="resource-value">{{ displayResourceValue(item) }}</p>
                <p v-if="item.category || item.tags" class="resource-meta">
                  {{ [item.category, item.tags].filter(Boolean).join(' · ') }}
                </p>
              </div>
              <div class="resource-actions">
                <button v-if="isHttpLink(item.url)" type="button" @click="openResource(item)">打开</button>
                <button v-else type="button" @click="copyResource(item)">复制</button>
              </div>
            </article>
          </div>
          <div v-else class="empty-inline">
            <p>还没有已保存的资源记录。</p>
          </div>
        </section>
      </template>

      <section v-else class="knowledge-panel notes-panel">
        <div class="panel-head">
          <div>
            <h2>最近笔记</h2>
            <p v-if="bridge">最近打开的授权目录笔记，点开即可继续阅读。</p>
            <p v-else>当前为浏览器环境</p>
          </div>
          <button v-if="bridge" type="button" class="section-link" @click="router.push('/local-library')">
            浏览笔记 <ArrowRight :size="13" />
          </button>
        </div>

        <div v-if="localLoading" class="space-y-3">
          <Skeleton v-for="i in 4" :key="i" :width="i % 2 ? '72%' : '90%'" height="18px" />
        </div>
        <p v-else-if="localFailed" class="inline-alert" role="alert">
          {{ localUnavailableReason }}<button type="button" @click="loadLocal">重试</button>
        </p>
        <div v-else-if="localRecent.length" class="local-list">
          <button
            v-for="item in localRecent"
            :key="item.id"
            type="button"
            class="local-row"
            @click="openNote(item)"
          >
            <span class="resource-icon"><FileText :size="15" /></span>
            <span class="min-w-0 flex-1">
              <span class="resource-name static">{{ item.title }}</span>
              <span class="resource-meta">
                {{ item.kind === 'work' ? '工作笔记' : '学习笔记' }} · {{ item.root }}
              </span>
            </span>
            <ArrowRight :size="14" class="row-arrow" />
          </button>
        </div>
        <div v-else-if="!bridge" class="local-unavailable">
          <span class="empty-icon"><FolderLock :size="20" /></span>
          <h3>本地 Markdown 仅在桌面端可读</h3>
          <p>{{ localUnavailableReason }}</p>
          <p>网页端仍可搜索工作台记录，不会显示空结果冒充本机检索完成。</p>
        </div>
        <div v-else class="local-unavailable">
          <span class="empty-icon"><FileText :size="20" /></span>
          <h3>还没有可浏览的笔记</h3>
          <p>已授权目录内暂时没有近期 Markdown 笔记。</p>
          <button type="button" class="v2-btn" @click="router.push('/local-library')">
            浏览本地笔记
          </button>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.knowledge-page {
  width: 100%;
  max-width: 960px;
  margin-inline: auto;
  padding: 28px clamp(16px, 3vw, 40px) 64px;
}
.knowledge-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 18px;
}
.eyebrow {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--accent);
  font-size: 10.5px;
  font-weight: 750;
  letter-spacing: 0.12em;
}
.knowledge-head h1 {
  margin-top: 3px;
  color: var(--text-strong);
  font-family: 'Iowan Old Style', 'Songti SC', 'STSong', 'Noto Serif CJK SC', serif;
  font-size: clamp(28px, 4vw, 36px);
  font-weight: 650;
  line-height: 1.15;
}
.sub {
  margin-top: 5px;
  color: var(--text-muted);
  font-size: 12.5px;
  line-height: 1.55;
}
.back-link {
  display: inline-flex;
  flex: none;
  align-items: center;
  gap: 5px;
  height: 32px;
  padding: 0 9px;
  border: 1px solid var(--border);
  border-radius: 8px;
  color: var(--text-muted);
  font-size: 11.5px;
  font-weight: 600;
}
.back-link:hover {
  border-color: var(--border-strong);
  color: var(--text-strong);
}
.search-band {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 20px;
  padding: 0 7px 0 14px;
  border: 1px solid var(--border);
  border-radius: 12px;
  background: var(--bg-surface);
  color: var(--text-muted);
  box-shadow: var(--shadow-soft);
}
.search-band input {
  height: 46px;
  min-width: 0;
  flex: 1;
  border: 0;
  background: transparent;
  color: var(--text-strong);
  font-size: 13.5px;
  outline: none;
}
.search-band input::placeholder {
  color: var(--text-faint);
}
.search-band button {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 33px;
  padding: 0 12px;
  border-radius: 8px;
  background: var(--accent);
  color: var(--accent-contrast);
  font-size: 12.5px;
  font-weight: 600;
}
.scope-note {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 18px;
  margin-top: 9px;
  padding: 0 3px;
  color: var(--text-faint);
  font-size: 11px;
}
.scope-note span {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}
.knowledge-panel {
  margin-top: 18px;
  padding: 18px 20px;
  border: 1px solid var(--border);
  border-radius: 14px;
  background: var(--bg-surface);
  box-shadow: var(--shadow-soft);
}
.panel-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
}
.panel-head h2 {
  color: var(--text-strong);
  font-size: 15px;
  font-weight: 680;
}
.panel-head p {
  margin-top: 2px;
  color: var(--text-muted);
  font-size: 11.5px;
  line-height: 1.5;
}
.section-link {
  display: inline-flex;
  flex: none;
  align-items: center;
  gap: 3px;
  color: var(--accent);
  font-size: 11.5px;
  font-weight: 600;
}
.resource-list,
.local-list {
  display: grid;
}
.resource-row,
.local-row {
  display: flex;
  min-width: 0;
  align-items: flex-start;
  gap: 10px;
  padding: 10px 0;
  border-bottom: 1px solid var(--border);
  text-align: left;
}
.resource-row:last-child,
.local-row:last-child {
  border-bottom: 0;
}
.local-row {
  align-items: center;
}
.resource-icon {
  display: grid;
  width: 30px;
  height: 30px;
  flex: none;
  place-items: center;
  border-radius: 8px;
  background: var(--bg-subtle);
  color: var(--text-muted);
}
.resource-name {
  display: block;
  max-width: 100%;
  overflow: hidden;
  color: var(--text-strong);
  font-size: 13px;
  font-weight: 650;
  text-align: left;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.resource-name:not(.static):hover {
  color: var(--accent);
}
.resource-desc {
  margin-top: 2px;
  color: var(--text-muted);
  font-size: 11.5px;
  line-height: 1.45;
}
.resource-value {
  margin-top: 3px;
  overflow: hidden;
  color: var(--text-faint);
  font-family: var(--font-mono);
  font-size: 10.5px;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.resource-meta {
  display: block;
  margin-top: 3px;
  color: var(--text-faint);
  font-size: 10.5px;
}
.resource-actions {
  display: flex;
  flex: none;
  gap: 4px;
}
.resource-actions button {
  height: 27px;
  padding: 0 8px;
  border: 1px solid var(--border);
  border-radius: 7px;
  color: var(--text-muted);
  font-size: 10.5px;
  font-weight: 600;
}
.resource-actions button:hover {
  border-color: var(--border-strong);
  color: var(--text-strong);
}
.row-arrow {
  flex: none;
  color: var(--text-faint);
}
.inline-alert {
  padding: 10px 11px;
  border-radius: 8px;
  background: var(--tag-red-soft);
  color: var(--tag-red-text);
  font-size: 11.5px;
  line-height: 1.5;
}
.inline-alert button {
  margin-left: 6px;
  color: inherit;
  font-weight: 700;
  text-decoration: underline;
}
.empty-inline {
  padding: 12px 0 2px;
  color: var(--text-muted);
  font-size: 11.5px;
}
.local-unavailable {
  display: grid;
  max-width: 500px;
  justify-items: start;
  gap: 5px;
  padding: 10px 0 2px;
}
.empty-icon {
  display: grid;
  width: 38px;
  height: 38px;
  place-items: center;
  border-radius: 11px;
  background: var(--bg-subtle);
  color: var(--text-muted);
}
.local-unavailable h3 {
  margin-top: 2px;
  color: var(--text-strong);
  font-size: 13px;
  font-weight: 680;
}
.local-unavailable p {
  color: var(--text-muted);
  font-size: 11.5px;
  line-height: 1.55;
}
.v2-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 32px;
  margin-top: 4px;
  padding: 0 10px;
  border: 1px solid var(--border);
  border-radius: 8px;
  color: var(--text);
  font-size: 11.5px;
  font-weight: 600;
}
.v2-btn:hover {
  border-color: var(--border-strong);
  color: var(--text-strong);
}
@media (max-width: 560px) {
  .knowledge-page {
    padding: 22px 14px 88px;
  }
  .knowledge-head {
    align-items: flex-start;
    flex-direction: column;
    gap: 10px;
  }
  .knowledge-panel {
    padding: 15px;
  }
  .sub {
    font-size: 12px;
  }
  .resource-row {
    flex-wrap: wrap;
  }
  .resource-actions {
    width: 100%;
    padding-left: 40px;
  }
}
</style>
