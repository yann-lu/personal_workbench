<script setup lang="ts">
import {
  FolderLock,
  FolderPlus,
  ListTree,
  PanelLeft,
  Pencil,
  Plus,
  Save,
  Search,
  Settings2,
} from 'lucide-vue-next'
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import Skeleton from '@/shared/ui/Skeleton.vue'
import EmptyState from '@/shared/ui/EmptyState.vue'
import { useToastStore } from '@/shared/ui/toast-store'
import { renderMarkdown } from '@/shared/lib/markdown'
import {
  getDesktopBridge,
  type LocalHit,
  type LocalNote,
  type LocalRoot,
  type LocalTree,
  type LocalTreeNode,
} from '@/shared/lib/desktop'
import NoteTreeNode from './local-library/NoteTreeNode.vue'
import LibrarySettingsDialog from './local-library/LibrarySettingsDialog.vue'
import {
  dirname,
  filterTree,
  flattenFiles,
  parseOutline,
  resolveRelativeLink,
} from './local-library/tree-utils'

const bridge = getDesktopBridge()
const toast = useToastStore()

const roots = ref<LocalRoot[]>([])
const recent = ref<LocalHit[]>([])
const activeRootId = ref<string | null>(null)
const tree = ref<LocalTree | null>(null)
const selectedId = ref<string | null>(null)
const note = ref<LocalNote | null>(null)
const draft = ref('')
const editMode = ref<'read' | 'edit' | 'split'>('read')
const filter = ref('')
const expanded = ref(new Set<string>())
const loading = ref(false)
const reading = ref(false)
const saving = ref(false)
const error = ref('')
const settingsOpen = ref(false)
const busy = ref(false)
const mobileTree = ref(false)
const mobileOutline = ref(false)
const narrow = ref(false)

const fileIndex = computed(() => {
  if (!tree.value) return new Map<string, LocalTreeNode>()
  const map = new Map<string, LocalTreeNode>()
  for (const file of flattenFiles(tree.value.children)) {
    if (file.id) map.set(file.relativePath, file)
  }
  return map
})

const filteredChildren = computed(() => {
  if (!tree.value) return []
  return filterTree(tree.value.children, filter.value)
})

const dirty = computed(() => note.value && draft.value !== note.value.content)
const breadcrumbs = computed(() => {
  if (!note.value) return []
  const parts = note.value.relativePath.split('/')
  const crumbs: { label: string; path: string }[] = [{ label: note.value.root, path: '' }]
  let acc = ''
  for (let i = 0; i < parts.length; i++) {
    acc = acc ? `${acc}/${parts[i]}` : parts[i]
    crumbs.push({ label: parts[i], path: acc })
  }
  return crumbs
})
const rendered = computed(() => renderMarkdown(draft.value || note.value?.content || ''))
const outline = computed(() => parseOutline(draft.value || note.value?.content || ''))

function matchNarrow() {
  narrow.value = window.matchMedia('(max-width: 1023px)').matches
}

async function loadRoots() {
  if (!bridge) return
  loading.value = true
  error.value = ''
  try {
    roots.value = await bridge.localRoots()
    recent.value = await bridge.localRecent()
    if (!activeRootId.value && roots.value.length) {
      activeRootId.value = roots.value.find((r) => r.kind === 'work')?.id ?? roots.value[0].id
    }
    if (activeRootId.value) await loadTree(activeRootId.value)
  } catch {
    error.value = '桌面本地索引不可用，请检查 HTTPS 可信来源配置'
  } finally {
    loading.value = false
  }
}

async function loadTree(rootId: string) {
  if (!bridge) return
  loading.value = true
  try {
    tree.value = await bridge.localTree(rootId)
    expanded.value = new Set([...expanded.value, ''])
    for (const file of flattenFiles(tree.value.children)) {
      const dir = dirname(file.relativePath)
      if (dir) expanded.value.add(dir)
    }
  } catch (e) {
    error.value = e instanceof Error ? e.message : '目录树加载失败'
  } finally {
    loading.value = false
  }
}

async function openNote(id: string) {
  if (!bridge) return
  if (dirty.value && !window.confirm('当前笔记未保存，确定切换？')) return
  reading.value = true
  error.value = ''
  try {
    note.value = await bridge.localRead(id)
    draft.value = note.value.content
    selectedId.value = id
    editMode.value = 'read'
    mobileTree.value = false
  } catch {
    error.value = '无法读取笔记'
  } finally {
    reading.value = false
  }
}

function toggleFolder(path: string) {
  const next = new Set(expanded.value)
  if (next.has(path)) next.delete(path)
  else next.add(path)
  expanded.value = next
}

async function saveNote() {
  if (!bridge || !note.value || saving.value) return
  saving.value = true
  try {
    const result = await bridge.localSave(note.value.id, draft.value, note.value.mtimeMs)
    if (result.stale) {
      error.value = '文件已被外部修改，请重新打开后再保存'
      return
    }
    note.value = {
      ...note.value,
      content: draft.value,
      mtimeMs: result.mtimeMs,
      updatedAt: result.updatedAt,
      title: result.title ?? note.value.title,
    }
    toast.success('笔记已保存')
    await loadTree(activeRootId.value!)
    recent.value = await bridge.localRecent()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '保存失败'
  } finally {
    saving.value = false
  }
}

function cancelEdit() {
  if (!note.value) return
  draft.value = note.value.content
  editMode.value = 'read'
}

function onReaderClick(event: MouseEvent) {
  const target = event.target as HTMLElement | null
  const anchor = target?.closest('a')
  if (!anchor || !note.value) return
  const href = anchor.getAttribute('href') || ''
  const resolved = resolveRelativeLink(note.value.relativePath, href)
  if (!resolved) return
  event.preventDefault()
  const hit = fileIndex.value.get(resolved)
  if (hit?.id) void openNote(hit.id)
  else error.value = '链接目标不在当前目录索引中'
}

async function addRoot(kind: 'work' | 'study', excludes: string[]) {
  if (!bridge) return
  busy.value = true
  try {
    await bridge.localAddRoot(kind, excludes)
    await loadRoots()
    toast.success('目录已授权')
  } catch (e) {
    error.value = e instanceof Error ? e.message : '授权失败'
  } finally {
    busy.value = false
  }
}

async function updateExcludes(id: string, excludes: string[]) {
  if (!bridge) return
  try {
    await bridge.localSetExcludes(id, excludes)
    await loadRoots()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '更新失败'
  }
}

async function revokeRoot(id: string) {
  if (!bridge || !window.confirm('撤销目录授权并清理索引？')) return
  try {
    await bridge.localRemoveRoot(id)
    if (activeRootId.value === id) {
      activeRootId.value = null
      tree.value = null
      note.value = null
    }
    await loadRoots()
  } catch {
    error.value = '撤销失败'
  }
}

async function createFolder() {
  if (!bridge || !activeRootId.value) return
  const base = note.value ? dirname(note.value.relativePath) : ''
  const relativePath = window.prompt('新建文件夹（相对路径）', base ? `${base}/新文件夹` : '新文件夹')
  if (!relativePath?.trim()) return
  try {
    await bridge.localCreateFolder(activeRootId.value, relativePath.trim())
    await loadTree(activeRootId.value)
    expanded.value.add(relativePath.trim())
    toast.success('文件夹已创建')
  } catch (e) {
    error.value = e instanceof Error ? e.message : '创建失败'
  }
}

async function createNote() {
  if (!bridge || !activeRootId.value) return
  const title = window.prompt('笔记标题', '未命名笔记')
  if (!title?.trim()) return
  const relativeDir = note.value ? dirname(note.value.relativePath) : ''
  try {
    const created = await bridge.localCreateNote(activeRootId.value, relativeDir, title.trim())
    await loadTree(activeRootId.value)
    await openNote(created.id)
    editMode.value = 'edit'
    toast.success('笔记已创建')
  } catch (e) {
    error.value = e instanceof Error ? e.message : '创建失败'
  }
}

function onKey(e: KeyboardEvent) {
  if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 's') {
    e.preventDefault()
    if (dirty.value) void saveNote()
  }
}

watch(activeRootId, (id) => {
  if (id) void loadTree(id)
})

onMounted(() => {
  matchNarrow()
  window.addEventListener('resize', matchNarrow)
  document.addEventListener('keydown', onKey)
  void loadRoots()
})
onBeforeUnmount(() => {
  window.removeEventListener('resize', matchNarrow)
  document.removeEventListener('keydown', onKey)
})
</script>

<template>
  <div class="library-page">
    <header class="library-header">
      <div>
        <h1>本地笔记</h1>
        <p>在授权目录内预览与编辑 Markdown；正文与索引仅存本机，不写云端。</p>
      </div>
      <div class="library-actions">
        <button v-if="narrow && bridge" type="button" class="ghost-btn" @click="mobileTree = !mobileTree">
          <PanelLeft :size="16" />目录
        </button>
        <button v-if="bridge" type="button" class="ghost-btn" @click="settingsOpen = true">
          <Settings2 :size="16" />目录管理
        </button>
      </div>
    </header>

    <p v-if="error" role="alert" class="alert">{{ error }}</p>

    <section v-if="!bridge" class="panel empty-shell">
      <EmptyState
        title="请在桌面端打开本地笔记"
        hint="浏览器无法访问本机目录。使用 Mac 桌面壳授权工作/学习文件夹后，可在此浏览、编辑 Markdown。"
      >
        <RouterLink to="/search" class="text-accent">前往统一搜索</RouterLink>
      </EmptyState>
    </section>

    <Skeleton v-else-if="loading && !tree" height="320px" />

    <section v-else-if="!roots.length" class="panel empty-shell">
      <EmptyState
        title="尚未授权目录"
        hint="点击「目录管理」选择工作或学习文件夹，即可建立笔记目录树。"
        cta="去授权"
        @action="settingsOpen = true"
      />
    </section>

    <div v-else class="library-layout">
      <aside class="tree-panel" :class="{ 'mobile-open': mobileTree }">
        <div class="tree-toolbar">
          <select v-model="activeRootId" class="root-select" aria-label="授权目录">
            <option v-for="root in roots" :key="root.id" :value="root.id">
              {{ root.name }}（{{ root.kind === 'work' ? '工作' : '学习' }}）
            </option>
          </select>
          <div class="tree-search">
            <Search :size="14" />
            <input v-model="filter" type="search" placeholder="筛选笔记…" aria-label="筛选笔记" />
          </div>
          <div class="tree-actions">
            <button type="button" class="ghost-btn" @click="createNote"><Plus :size="14" />新建笔记</button>
            <button type="button" class="ghost-btn" @click="createFolder"><FolderPlus :size="14" />新建文件夹</button>
          </div>
        </div>
        <section v-if="recent.length" class="recent-block">
          <h3>最近修改</h3>
          <button
            v-for="hit in recent.slice(0, 6)"
            :key="hit.id"
            type="button"
            class="recent-item"
            @click="openNote(hit.id)"
          >
            <strong>{{ hit.title }}</strong>
            <span>{{ hit.relativePath }}</span>
          </button>
        </section>
        <nav class="tree-scroll" aria-label="笔记目录树">
          <NoteTreeNode
            v-for="node in filteredChildren"
            :key="node.relativePath"
            :node="node"
            :depth="0"
            :selected-id="selectedId"
            :expanded="expanded"
            @select="openNote"
            @toggle="toggleFolder"
          />
          <p v-if="!filteredChildren.length" class="text-sm text-muted px-2 py-4">没有匹配的笔记</p>
        </nav>
      </aside>

      <main class="reader-panel">
        <template v-if="note">
          <nav class="breadcrumbs" aria-label="路径">
            <span v-for="(crumb, index) in breadcrumbs" :key="crumb.path + index">
              <span v-if="index">/</span>{{ crumb.label }}
            </span>
          </nav>
          <header class="reader-header">
            <h2>{{ note.title }}</h2>
            <div class="reader-tools">
              <span v-if="dirty" class="dirty">未保存</span>
              <time class="meta">{{ note.updatedAt.replace('T', ' ').slice(0, 16) }}</time>
              <div class="mode-toggle">
                <button type="button" :class="{ on: editMode === 'read' }" @click="editMode = 'read'">阅读</button>
                <button type="button" :class="{ on: editMode === 'edit' }" @click="editMode = 'edit'">
                  <Pencil :size="14" />编辑
                </button>
                <button type="button" :class="{ on: editMode === 'split' }" @click="editMode = 'split'">分屏</button>
              </div>
              <button
                v-if="dirty"
                type="button"
                class="primary-btn"
                :disabled="saving"
                @click="saveNote"
              >
                <Save :size="14" />保存
              </button>
              <button v-if="dirty" type="button" class="ghost-btn" @click="cancelEdit">取消</button>
              <button
                v-if="narrow"
                type="button"
                class="ghost-btn"
                @click="mobileOutline = !mobileOutline"
              >
                <ListTree :size="14" />大纲
              </button>
            </div>
          </header>
          <div class="reader-body" :class="editMode">
            <textarea
              v-if="editMode !== 'read'"
              v-model="draft"
              class="editor"
              aria-label="Markdown 正文"
            />
            <article
              v-if="editMode !== 'edit'"
              class="markdown-body prose"
              v-html="rendered"
              @click="onReaderClick"
            />
            <aside v-if="!narrow || mobileOutline" class="outline">
              <h3>大纲</h3>
              <button
                v-for="(item, index) in outline"
                :key="index + item.text"
                type="button"
                class="outline-item"
                :style="{ paddingLeft: `${6 + (item.level - 1) * 10}px` }"
              >
                {{ item.text }}
              </button>
              <p v-if="!outline.length" class="text-xs text-muted">无标题</p>
            </aside>
          </div>
        </template>
        <EmptyState
          v-else
          title="选择一篇笔记"
          hint="从左侧目录树或「最近修改」打开 Markdown；支持相对链接跳转与同目录新建。"
        />
      </main>
    </div>

    <LibrarySettingsDialog
      :open="settingsOpen"
      :roots="roots"
      :busy="busy"
      @close="settingsOpen = false"
      @add="addRoot"
      @update-excludes="updateExcludes"
      @revoke="revokeRoot"
    />
    <button
      v-if="narrow && mobileTree"
      type="button"
      class="drawer-backdrop"
      aria-label="关闭目录"
      @click="mobileTree = false"
    />
  </div>
</template>

<style scoped>
.library-page {
  height: 100%;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: var(--bg-canvas);
}
.library-header {
  display: flex;
  flex-wrap: wrap;
  gap: 12px 20px;
  align-items: flex-start;
  justify-content: space-between;
  padding: clamp(16px, 2vw, 28px) clamp(16px, 2.4vw, 32px) 12px;
}
.library-header h1 {
  font-size: clamp(22px, 2vw, 26px);
  font-weight: 700;
}
.library-header p {
  margin-top: 4px;
  font-size: 13px;
  color: var(--text-muted);
}
.library-actions {
  display: flex;
  gap: 8px;
}
.alert {
  margin: 0 clamp(16px, 2.4vw, 32px) 8px;
  padding: 10px 14px;
  border-radius: 8px;
  background: var(--tag-red-soft);
  color: var(--tag-red-text);
  font-size: 13px;
}
.library-layout {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: minmax(240px, 300px) minmax(0, 1fr);
  gap: 12px;
  padding: 0 clamp(12px, 2vw, 24px) 16px;
}
.tree-panel {
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: var(--bg-surface);
  border: 1px solid var(--border);
  border-radius: 14px;
  box-shadow: var(--shadow-soft);
}
.tree-toolbar {
  padding: 12px;
  border-bottom: 1px solid var(--border);
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.root-select {
  width: 100%;
  border-radius: 8px;
  border: 1px solid var(--control-border);
  padding: 8px 10px;
  font-size: 13px;
  background: var(--bg-surface);
}
.tree-search {
  display: flex;
  align-items: center;
  gap: 8px;
  border: 1px solid var(--control-border);
  border-radius: 8px;
  padding: 0 10px;
}
.tree-search input {
  flex: 1;
  border: 0;
  background: transparent;
  padding: 8px 0;
  font-size: 13px;
}
.tree-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.recent-block {
  padding: 10px 12px 4px;
  border-bottom: 1px solid var(--border);
}
.recent-block h3 {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-muted);
  margin-bottom: 6px;
}
.recent-item {
  display: block;
  width: 100%;
  text-align: left;
  padding: 6px 4px;
  border-radius: 6px;
  font-size: 12px;
}
.recent-item:hover {
  background: var(--bg-hover);
}
.recent-item span {
  display: block;
  color: var(--text-muted);
  font-size: 11px;
}
.tree-scroll {
  flex: 1;
  overflow: auto;
  padding: 8px 6px 12px;
}
.reader-panel {
  min-height: 0;
  min-width: 0;
  display: flex;
  flex-direction: column;
  background: var(--bg-surface);
  border: 1px solid var(--border);
  border-radius: 14px;
  box-shadow: var(--shadow-soft);
  padding: clamp(12px, 1.6vw, 20px);
}
.breadcrumbs {
  font-size: 12px;
  color: var(--text-muted);
  margin-bottom: 8px;
}
.reader-header {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 16px;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}
.reader-header h2 {
  font-size: 20px;
  font-weight: 700;
}
.reader-tools {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  font-size: 12px;
}
.dirty {
  color: var(--tag-orange-text);
  font-weight: 600;
}
.meta {
  color: var(--text-muted);
}
.mode-toggle {
  display: inline-flex;
  border: 1px solid var(--border);
  border-radius: 8px;
  overflow: hidden;
}
.mode-toggle button {
  padding: 6px 10px;
  font-size: 12px;
  display: inline-flex;
  align-items: center;
  gap: 4px;
}
.mode-toggle button.on {
  background: var(--accent-soft);
  color: var(--accent);
  font-weight: 600;
}
.reader-body {
  flex: 1;
  min-height: 0;
  display: grid;
  gap: 12px;
}
.reader-body.read {
  grid-template-columns: minmax(0, 1fr) 200px;
}
.reader-body.edit {
  grid-template-columns: minmax(0, 1fr);
}
.reader-body.split {
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
}
.editor {
  width: 100%;
  min-height: 280px;
  height: 100%;
  resize: vertical;
  border-radius: 12px;
  border: 1px solid var(--control-border);
  padding: 14px;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 13px;
  line-height: 1.6;
  background: var(--bg-canvas);
}
.markdown-body {
  overflow: auto;
  padding: 4px 6px 12px;
  min-height: 200px;
}
.outline {
  border-left: 1px solid var(--border);
  padding-left: 10px;
  overflow: auto;
}
.outline h3 {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-muted);
  margin-bottom: 6px;
}
.outline-item {
  display: block;
  width: 100%;
  text-align: left;
  font-size: 12px;
  padding: 4px 0;
  color: var(--text-secondary);
}
.ghost-btn,
.primary-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  border-radius: 8px;
  padding: 7px 12px;
  font-size: 12px;
  font-weight: 500;
}
.ghost-btn {
  border: 1px solid var(--border);
  background: var(--bg-surface);
}
.primary-btn {
  background: var(--accent);
  color: var(--accent-contrast);
}
.empty-shell {
  margin: 0 clamp(12px, 2vw, 24px);
}
.drawer-backdrop {
  position: fixed;
  inset: 0;
  background: rgba(10, 18, 24, 0.35);
  z-index: 40;
}
@media (max-width: 1023px) {
  .library-layout {
    grid-template-columns: minmax(0, 1fr);
  }
  .tree-panel {
    position: fixed;
    z-index: 50;
    top: 72px;
    left: 12px;
    right: 12px;
    bottom: 12px;
    transform: translateX(-110%);
    transition: transform 0.2s ease;
  }
  .tree-panel.mobile-open {
    transform: translateX(0);
  }
  .reader-body.read {
    grid-template-columns: minmax(0, 1fr);
  }
  .outline {
    border-left: 0;
    border-top: 1px solid var(--border);
    padding-top: 10px;
  }
}
</style>