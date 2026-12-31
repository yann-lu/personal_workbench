<script setup lang="ts">
import '@/shared/lib/md-editor-setup'
import { MdCatalog, MdEditor } from 'md-editor-v3'
import type { ExposeParam } from 'md-editor-v3'
import {
  ArrowLeft,
  FolderLock,
  FolderPlus,
  PanelLeft,
  Plus,
  Save,
  Search,
  Settings2,
} from 'lucide-vue-next'
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import { useRoute, useRouter } from 'vue-router'
import Skeleton from '@/shared/ui/Skeleton.vue'
import EmptyState from '@/shared/ui/EmptyState.vue'
import { useToastStore } from '@/shared/ui/toast-store'
import { useThemeStore } from '@/stores/theme'
import {
  LOCAL_NOTE_EDITOR_ID,
  localNoteToolbarsExclude,
} from '@/shared/lib/md-editor-setup'
import { titleAfterFrontMatter } from '@/shared/lib/yaml-front-matter'
import {
  getDesktopBridge,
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
  resolveRelativeLink,
} from './local-library/tree-utils'

type ViewMode = 'read' | 'edit' | 'split'

const bridge = getDesktopBridge()
const route = useRoute()
const router = useRouter()
const toast = useToastStore()
const themeStore = useThemeStore()

const roots = ref<LocalRoot[]>([])
const activeRootId = ref<string | null>(null)
const tree = ref<LocalTree | null>(null)
const selectedId = ref<string | null>(null)
const note = ref<LocalNote | null>(null)
const draft = ref('')
const viewMode = ref<ViewMode>('read')
const filter = ref('')
const expanded = ref(new Set<string>())
const loading = ref(false)
const saving = ref(false)
const error = ref('')
const settingsOpen = ref(false)
const busy = ref(false)
const mobileTree = ref(false)
const catalogOpen = ref(true)
const narrow = ref(false)
const editorRef = ref<ExposeParam>()
const sourceBack = computed(() => {
  const from = route.query.from
  if (typeof from !== 'string' || !from.startsWith('/') || from.startsWith('//')) return null
  if (from.startsWith('/issues/')) return { path: from, label: '返回问题' }
  if (from.startsWith('/requirements')) return { path: from, label: '返回需求' }
  if (from.startsWith('/learning')) return { path: from, label: '返回学习' }
  if (from.startsWith('/search')) return { path: from, label: '返回搜索' }
  return { path: from, label: '返回来源' }
})

const editorTheme = computed(() => (themeStore.mode === 'dark' ? 'dark' : 'light'))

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
const displayTitle = computed(() => {
  const fromBody = titleAfterFrontMatter(draft.value || note.value?.content || '')
  return fromBody || note.value?.title || '未命名'
})
const breadcrumbs = computed(() => {
  if (!note.value) return []
  const parts = note.value.relativePath.split('/')
  const crumbs: { label: string }[] = [{ label: note.value.root }]
  for (const part of parts) crumbs.push({ label: part })
  return crumbs
})

function matchNarrow() {
  narrow.value = window.matchMedia('(max-width: 1023px)').matches
}

async function applyViewMode() {
  await nextTick()
  const editor = editorRef.value
  if (!editor) return
  if (viewMode.value === 'read') {
    editor.togglePreviewOnly(true)
  } else {
    editor.togglePreviewOnly(false)
    editor.togglePreview(viewMode.value === 'split')
  }
}

watch(viewMode, () => void applyViewMode())

async function loadRoots() {
  if (!bridge) return
  loading.value = true
  error.value = ''
  try {
    roots.value = await bridge.localRoots()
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
  error.value = ''
  try {
    note.value = await bridge.localRead(id)
    draft.value = note.value.content
    selectedId.value = id
    viewMode.value = 'read'
    mobileTree.value = false
    await applyViewMode()
  } catch {
    error.value = '无法读取笔记'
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
  } catch (e) {
    error.value = e instanceof Error ? e.message : '保存失败'
  } finally {
    saving.value = false
  }
}

function bindPreviewLinks() {
  const wrap = document.getElementById(`${LOCAL_NOTE_EDITOR_ID}-preview-wrapper`)
  if (!wrap || (wrap as HTMLElement & { dataset: { wbBound?: string } }).dataset.wbBound) return
  wrap.addEventListener('click', onPreviewClick)
  ;(wrap as HTMLElement & { dataset: { wbBound?: string } }).dataset.wbBound = '1'
}

function onPreviewClick(event: MouseEvent) {
  const anchor = (event.target as HTMLElement | null)?.closest('a')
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
    viewMode.value = 'edit'
    await applyViewMode()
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

watch(
  () => route.query.note,
  (id, previous) => {
    if (bridge && typeof id === 'string' && id && id !== previous) void openNote(id)
  },
)

onMounted(async () => {
  matchNarrow()
  window.addEventListener('resize', matchNarrow)
  document.addEventListener('keydown', onKey)
  await loadRoots()
  const noteId = route.query.note
  if (bridge && typeof noteId === 'string' && noteId) await openNote(noteId)
})
onBeforeUnmount(() => {
  window.removeEventListener('resize', matchNarrow)
  document.removeEventListener('keydown', onKey)
})
</script>

<template>
  <div class="notes-page">
    <header class="notes-top">
      <div>
        <button
          v-if="sourceBack"
          type="button"
          class="notes-back"
          @click="router.push(sourceBack.path)"
        >
          <ArrowLeft :size="14" />{{ sourceBack.label }}
        </button>
        <h1>本地笔记</h1>
        <p>授权目录内浏览与编辑 Markdown，内容仅保存在本机。</p>
      </div>
      <div class="notes-top-actions">
        <button v-if="narrow && bridge" type="button" class="btn-ghost" @click="mobileTree = !mobileTree">
          <PanelLeft :size="16" />目录
        </button>
        <button v-if="bridge" type="button" class="btn-ghost" @click="settingsOpen = true">
          <Settings2 :size="16" />目录管理
        </button>
      </div>
    </header>

    <p v-if="error" role="alert" class="notes-alert">{{ error }}</p>

    <section v-if="!bridge" class="panel notes-empty">
      <EmptyState
        title="请在桌面端打开本地笔记"
        hint="浏览器无法访问本机目录。请使用 Mac 桌面壳授权文件夹后在此编辑。"
      >
        <RouterLink to="/search" class="text-accent">前往统一搜索</RouterLink>
      </EmptyState>
    </section>

    <Skeleton v-else-if="loading && !tree" height="360px" />

    <section v-else-if="!roots.length" class="panel notes-empty">
      <EmptyState title="尚未授权目录" hint="点击目录管理选择工作/学习文件夹。" cta="去授权" @action="settingsOpen = true" />
    </section>

    <div v-else class="notes-layout">
      <aside class="panel notes-tree" :class="{ 'is-open': mobileTree }">
        <select v-model="activeRootId" class="root-select" aria-label="授权目录">
          <option v-for="root in roots" :key="root.id" :value="root.id">
            {{ root.name }}（{{ root.kind === 'work' ? '工作' : '学习' }}）
          </option>
        </select>
        <label class="tree-filter">
          <Search :size="15" />
          <input v-model="filter" type="search" placeholder="筛选笔记" aria-label="筛选笔记" />
        </label>
        <div class="tree-actions">
          <button type="button" class="btn-ghost" @click="createNote"><Plus :size="14" />新建笔记</button>
          <button type="button" class="btn-ghost" @click="createFolder"><FolderPlus :size="14" />新建文件夹</button>
        </div>
        <nav class="tree-body" aria-label="笔记目录">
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
        </nav>
      </aside>

      <section class="panel notes-editor-card">
        <template v-if="note">
          <div class="editor-top">
            <div class="crumbs">
              <span v-for="(crumb, i) in breadcrumbs" :key="i">
                <span v-if="i > 0" class="sep">/</span>{{ crumb.label }}
              </span>
            </div>
            <div class="editor-top-row">
              <h2>{{ displayTitle }}</h2>
              <div class="editor-controls">
                <span v-if="dirty" class="dirty-tag">未保存</span>
                <time class="meta">{{ note.updatedAt.replace('T', ' ').slice(0, 16) }}</time>
                <div class="mode-switch">
                  <button type="button" :class="{ active: viewMode === 'read' }" @click="viewMode = 'read'">阅读</button>
                  <button type="button" :class="{ active: viewMode === 'split' }" @click="viewMode = 'split'">分屏</button>
                  <button type="button" :class="{ active: viewMode === 'edit' }" @click="viewMode = 'edit'">编辑</button>
                </div>
                <button
                  type="button"
                  class="btn-primary"
                  :disabled="!dirty || saving"
                  @click="saveNote"
                >
                  <Save :size="14" />保存
                </button>
                <button
                  v-if="viewMode !== 'edit'"
                  type="button"
                  class="btn-ghost"
                  @click="catalogOpen = !catalogOpen"
                >
                  大纲
                </button>
              </div>
            </div>
          </div>
          <div class="editor-main">
            <div class="editor-surface">
              <MdEditor
                :id="LOCAL_NOTE_EDITOR_ID"
                ref="editorRef"
                v-model="draft"
                language="zh-CN"
                :theme="editorTheme"
                :preview="viewMode === 'split'"
                :footers="[]"
                :no-mermaid="true"
                :no-katex="true"
                :no-echarts="true"
                :toolbars-exclude="[...localNoteToolbarsExclude]"
                class="wb-md-editor"
                @on-save="saveNote"
                @on-remount="bindPreviewLinks"
                @on-html-changed="bindPreviewLinks"
              />
            </div>
            <aside v-if="catalogOpen && viewMode !== 'edit'" class="catalog-rail">
              <MdCatalog :editor-id="LOCAL_NOTE_EDITOR_ID" :theme="editorTheme" />
            </aside>
          </div>
        </template>
        <EmptyState
          v-else
          title="选择一篇笔记"
          hint="从左侧目录树打开 Markdown 文件。"
        />
      </section>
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
.notes-page {
  height: 100%;
  display: flex;
  flex-direction: column;
  min-height: 0;
  background: var(--bg-canvas);
}
.notes-top {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  padding: 20px 24px 10px;
}
.notes-top h1 {
  font-size: 24px;
  font-weight: 700;
}
.notes-back {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  margin-bottom: 7px;
  color: var(--text-muted);
  font-size: 12px;
}
.notes-back:hover {
  color: var(--accent);
}
.notes-top p {
  margin-top: 4px;
  color: var(--text-muted);
  font-size: 13px;
}
.notes-top-actions {
  display: flex;
  gap: 8px;
}
.notes-alert {
  margin: 0 24px 8px;
  padding: 10px 14px;
  border-radius: 10px;
  background: var(--tag-red-soft);
  color: var(--tag-red-text);
  font-size: 13px;
}
.notes-layout {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: 272px minmax(0, 1fr);
  gap: 14px;
  padding: 0 20px 18px;
}
.notes-tree {
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 14px;
}
.root-select,
.tree-filter input {
  width: 100%;
  border-radius: 10px;
  border: 1px solid var(--control-border);
  background: var(--bg-canvas);
  font-size: 13px;
}
.root-select {
  padding: 8px 10px;
}
.tree-filter {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 0 10px;
  border-radius: 10px;
  border: 1px solid var(--control-border);
  background: var(--bg-canvas);
  color: var(--text-muted);
}
.tree-filter input {
  border: 0;
  padding: 8px 0;
  background: transparent;
}
.tree-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.tree-body {
  flex: 1;
  overflow: auto;
  margin-top: 4px;
}
.notes-editor-card {
  min-height: 0;
  min-width: 0;
  display: flex;
  flex-direction: column;
  padding: 14px 16px 12px;
}
.editor-top {
  margin-bottom: 10px;
}
.crumbs {
  font-size: 12px;
  color: var(--text-muted);
}
.crumbs .sep {
  margin: 0 4px;
}
.editor-top-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 6px;
}
.editor-top-row h2 {
  font-size: 20px;
  font-weight: 700;
}
.editor-controls {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  font-size: 12px;
}
.dirty-tag {
  color: var(--tag-orange-text);
  font-weight: 600;
}
.meta {
  color: var(--text-muted);
}
.mode-switch {
  display: inline-flex;
  border-radius: 10px;
  overflow: hidden;
  border: 1px solid var(--border);
}
.mode-switch button {
  padding: 6px 10px;
  font-size: 12px;
}
.mode-switch button.active {
  background: var(--accent-soft);
  color: var(--accent);
  font-weight: 600;
}
.editor-main {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  gap: 10px;
}
.editor-surface {
  min-height: 0;
  min-width: 0;
  display: flex;
  flex-direction: column;
}
.catalog-rail {
  width: 200px;
  min-height: 0;
  overflow: auto;
  border-left: 1px solid var(--border);
  padding-left: 8px;
}
.notes-empty {
  margin: 0 20px 20px;
}
.btn-ghost,
.btn-primary {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  border-radius: 10px;
  padding: 7px 11px;
  font-size: 12px;
  font-weight: 500;
}
.btn-ghost {
  background: var(--bg-canvas);
  border: 1px solid var(--border);
}
.btn-primary {
  background: var(--accent);
  color: var(--accent-contrast);
}
.drawer-backdrop {
  position: fixed;
  inset: 0;
  z-index: 40;
  background: rgba(10, 18, 24, 0.35);
}
:deep(.wb-md-editor) {
  flex: 1;
  min-height: 0;
  height: 100%;
  border: 0;
  box-shadow: none;
}
:deep(.wb-md-editor .md-editor) {
  height: 100%;
  min-height: 420px;
  border-radius: 12px;
  border: 1px solid var(--border);
  background: var(--bg-canvas);
}
@media (max-width: 1023px) {
  .notes-layout {
    grid-template-columns: minmax(0, 1fr);
  }
  .notes-tree {
    position: fixed;
    z-index: 50;
    top: 72px;
    left: 12px;
    right: 12px;
    bottom: 12px;
    transform: translateX(-108%);
    transition: transform 0.2s ease;
  }
  .notes-tree.is-open {
    transform: translateX(0);
  }
  .catalog-rail {
    position: absolute;
    right: 8px;
    top: 120px;
    bottom: 12px;
    background: var(--bg-surface);
    border: 1px solid var(--border);
    border-radius: 12px;
    padding: 8px;
    z-index: 5;
    box-shadow: var(--shadow-soft);
  }
}
</style>
