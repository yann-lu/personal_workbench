<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { Blocks, Braces, Plus, Search, Sparkles, Upload } from 'lucide-vue-next'
import type {
  Capability,
  CapabilityStatus,
  CapabilityType,
  DesktopInfo,
} from '@/entities/capability/types'
import {
  deleteCapabilities,
  deleteCapability,
  listCapabilities,
  toggleCapabilityFavorite,
} from '@/entities/capability/api'
import { getDesktopBridge } from '@/shared/lib/desktop'
import Button from '@/shared/ui/Button.vue'
import Dialog from '@/shared/ui/Dialog.vue'
import EmptyState from '@/shared/ui/EmptyState.vue'
import { useToastStore } from '@/shared/ui/toast-store'
import CapabilityCard from './CapabilityCard.vue'
import CapabilityDetailDialog from './CapabilityDetailDialog.vue'
import CapabilityEditorDialog from './CapabilityEditorDialog.vue'
import CapabilityImportDialog from './CapabilityImportDialog.vue'
import { STATUS_META, STATUS_OPTIONS, TYPE_META } from './meta'

type TypeFilter = 'all' | CapabilityType

const toastStore = useToastStore()
const bridge = getDesktopBridge()
const route = useRoute()

const capabilities = ref<Capability[]>([])
const loading = ref(false)
const loadError = ref(false)
const desktopInfo = ref<DesktopInfo | null>(null)

const query = ref('')
const activeType = ref<TypeFilter>('all')
const statusFilter = ref<'all' | CapabilityStatus>('all')
const tagFilter = ref('all')

const editorOpen = ref(false)
const editing = ref<Capability | null>(null)
const editorDefaultType = ref<CapabilityType>('mcp')

const detailOpen = ref(false)
const detailCap = ref<Capability | null>(null)

const importOpen = ref(false)

const deleteTarget = ref<Capability | null>(null)
const deleting = ref(false)

const selectMode = ref(false)
const selectedIds = ref<Set<string>>(new Set())
const batchDeleteOpen = ref(false)
const batchDeleting = ref(false)

const typeTabs = computed(() => [
  { key: 'all' as const, label: '全部', icon: Blocks, count: capabilities.value.length },
  { key: 'mcp' as const, label: 'MCP', icon: Blocks, count: countType('mcp') },
  { key: 'skill' as const, label: 'Skill', icon: Sparkles, count: countType('skill') },
  { key: 'function' as const, label: 'Function', icon: Braces, count: countType('function') },
])

const allTags = computed(() => {
  const set = new Set<string>()
  for (const capability of capabilities.value) {
    for (const tag of capability.tags) set.add(tag)
  }
  return [...set].sort((a, b) => a.localeCompare(b))
})

const filtered = computed(() => {
  const keyword = query.value.trim().toLowerCase()
  return capabilities.value.filter((capability) => {
    if (activeType.value !== 'all' && capability.type !== activeType.value) return false
    if (statusFilter.value !== 'all' && capability.status !== statusFilter.value) return false
    if (tagFilter.value !== 'all' && !capability.tags.includes(tagFilter.value)) return false
    if (!keyword) return true
    const haystack = [
      capability.name,
      capability.summary,
      capability.description,
      capability.tags.join(' '),
    ]
      .join(' ')
      .toLowerCase()
    return haystack.includes(keyword)
  })
})

function countType(type: CapabilityType): number {
  return capabilities.value.filter((capability) => capability.type === type).length
}

function sortCapabilities(list: Capability[]): Capability[] {
  return [...list].sort((a, b) => {
    if (a.favorite !== b.favorite) return a.favorite ? -1 : 1
    return b.updatedAt.localeCompare(a.updatedAt)
  })
}

async function load(): Promise<void> {
  loading.value = true
  loadError.value = false
  try {
    capabilities.value = sortCapabilities(await listCapabilities())
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

function applyQueryFilters(): void {
  const type = route.query.type
  if (type === 'mcp' || type === 'skill' || type === 'function') activeType.value = type
}

function openRequestedCapability(): void {
  const id = route.query.capabilityId
  if (typeof id !== 'string' || !id) return
  const target = capabilities.value.find((item) => item.id === id)
  if (target) openDetail(target)
}

onMounted(async () => {
  applyQueryFilters()
  if (bridge) {
    try {
      desktopInfo.value = await bridge.info()
    } catch {
      desktopInfo.value = null
    }
  }
  await load()
  openRequestedCapability()
})

function openCreate(type?: CapabilityType): void {
  editing.value = null
  editorDefaultType.value = type ?? (activeType.value === 'all' ? 'mcp' : activeType.value)
  editorOpen.value = true
}

function openDetail(capability: Capability): void {
  detailCap.value = capability
  detailOpen.value = true
}

function editFromDetail(): void {
  if (!detailCap.value) return
  editing.value = detailCap.value
  editorOpen.value = true
}

function onSaved(capability: Capability): void {
  const index = capabilities.value.findIndex((item) => item.id === capability.id)
  if (index >= 0) capabilities.value[index] = capability
  else capabilities.value.push(capability)
  capabilities.value = sortCapabilities(capabilities.value)
  if (detailCap.value?.id === capability.id) detailCap.value = capability
}

async function onFavorite(capability: Capability): Promise<void> {
  try {
    onSaved(await toggleCapabilityFavorite(capability.id))
  } catch {
    // 拦截器统一提示
  }
}

function askDelete(capability: Capability): void {
  deleteTarget.value = capability
}

async function confirmDelete(): Promise<void> {
  const target = deleteTarget.value
  if (!target || deleting.value) return
  deleting.value = true
  try {
    await deleteCapability(target.id)
    capabilities.value = capabilities.value.filter((item) => item.id !== target.id)
    if (detailCap.value?.id === target.id) {
      detailOpen.value = false
      detailCap.value = null
    }
    deleteTarget.value = null
    toastStore.success('已删除')
  } catch {
    // 拦截器统一提示
  } finally {
    deleting.value = false
  }
}

/* ---------- 多选批量删除 ---------- */

const allSelected = computed(
  () => filtered.value.length > 0 && filtered.value.every((item) => selectedIds.value.has(item.id)),
)

function toggleSelectMode(): void {
  selectMode.value = !selectMode.value
  selectedIds.value = new Set()
  detailOpen.value = false
}

function toggleSelect(id: string): void {
  const next = new Set(selectedIds.value)
  if (next.has(id)) next.delete(id)
  else next.add(id)
  selectedIds.value = next
}

function toggleSelectAll(): void {
  selectedIds.value = allSelected.value
    ? new Set()
    : new Set(filtered.value.map((item) => item.id))
}

async function confirmBatchDelete(): Promise<void> {
  const ids = [...selectedIds.value]
  if (ids.length === 0 || batchDeleting.value) return
  batchDeleting.value = true
  try {
    await deleteCapabilities(ids)
    const deleted = new Set(ids)
    capabilities.value = capabilities.value.filter((item) => !deleted.has(item.id))
    if (detailCap.value && deleted.has(detailCap.value.id)) {
      detailOpen.value = false
      detailCap.value = null
    }
    selectedIds.value = new Set()
    selectMode.value = false
    batchDeleteOpen.value = false
    toastStore.success(`已删除 ${ids.length} 项`)
  } catch {
    // 拦截器统一提示
  } finally {
    batchDeleting.value = false
  }
}
</script>

<template>
  <div class="h-full overflow-y-auto">
    <div class="page anim-view">
      <header class="flex flex-wrap items-start gap-3">
        <div>
          <h1 class="text-[24px] font-extrabold leading-tight tracking-tight text-[var(--text-strong)]">
            能力库
          </h1>
          <p class="mt-1 text-[13px] text-[var(--text-muted)]">
            记录好用的 MCP、Skill 与 Function Calling，需要时随时取用。
          </p>
        </div>
        <div class="ml-auto flex flex-wrap items-center justify-end gap-2">
          <template v-if="selectMode">
            <span class="text-[12px] text-[var(--text-muted)]">已选 {{ selectedIds.size }} 项</span>
            <Button size="sm" variant="subtle" @click="toggleSelectAll">
              {{ allSelected ? '取消全选' : '全选' }}
            </Button>
            <Button
              size="sm"
              variant="danger"
              :disabled="selectedIds.size === 0"
              :loading="batchDeleting"
              @click="batchDeleteOpen = true"
            >
              删除所选
            </Button>
            <Button size="sm" variant="ghost" @click="toggleSelectMode">取消</Button>
          </template>
          <template v-else>
            <Button variant="ghost" @click="toggleSelectMode">选择</Button>
            <Button @click="importOpen = true">
              <Upload :size="14" /> 导入
            </Button>
            <Button variant="primary" @click="openCreate()">
              <Plus :size="14" /> 新建能力
            </Button>
          </template>
        </div>
      </header>

      <div
        v-if="desktopInfo"
        class="mt-3 flex items-center gap-2 rounded-[10px] bg-[var(--tag-green-soft)] px-3 py-2 text-[12px] text-[var(--tag-green-text)]"
      >
        <span class="h-1.5 w-1.5 rounded-full bg-[var(--tag-green-dot)]" />
        Mac 桌面版已连接，可扫描本地目录并一键安装。
      </div>

      <!-- 类型 Tab -->
      <div class="panel mt-6 flex flex-wrap items-center gap-1 rounded-b-none px-3 py-2" style="padding:10px 14px">
        <button
          v-for="tab in typeTabs"
          :key="tab.key"
          class="flex items-center gap-1.5 rounded-lg px-3 py-2 text-[13px] transition-colors"
          :class="
            activeType === tab.key
              ? 'bg-accent-soft font-semibold text-accent'
              : 'border-transparent text-[var(--text-muted)] hover:text-[var(--text)]'
          "
          @click="activeType = tab.key"
        >
          <component :is="tab.icon" :size="14" />
          {{ tab.label }}
          <span class="text-[11.5px] text-[var(--text-faint)]">{{ tab.count }}</span>
        </button>
      </div>

      <!-- 工具栏 -->
      <div class="panel flex flex-wrap items-center gap-2 rounded-t-none border-t-0" style="padding:14px 18px">
        <div class="relative min-w-[200px] max-w-[320px] flex-1">
          <Search :size="14" class="absolute left-2.5 top-1/2 -translate-y-1/2 text-[var(--text-faint)]" />
          <input
            v-model="query"
            class="h-8 w-full rounded-[8px] border border-[var(--control-border)] bg-[var(--bg-surface)] pl-8 pr-2.5 text-[12.5px] outline-none transition-colors hover:border-[var(--border-strong)] focus:border-[var(--accent)]"
            placeholder="搜索名称、用途、标签…"
          />
        </div>
        <select
          v-model="statusFilter"
          class="h-8 rounded-[8px] border border-[var(--control-border)] bg-[var(--bg-surface)] px-2 text-[12.5px] text-[var(--text)] outline-none"
        >
          <option value="all">全部状态</option>
          <option v-for="option in STATUS_OPTIONS" :key="option" :value="option">
            {{ STATUS_META[option].label }}
          </option>
        </select>
        <select
          v-if="allTags.length > 0"
          v-model="tagFilter"
          class="h-8 rounded-[8px] border border-[var(--control-border)] bg-[var(--bg-surface)] px-2 text-[12.5px] text-[var(--text)] outline-none"
        >
          <option value="all">全部标签</option>
          <option v-for="tag in allTags" :key="tag" :value="tag">#{{ tag }}</option>
        </select>
        <span class="ml-auto text-[11.5px] text-[var(--text-faint)]">{{ filtered.length }} 项</span>
      </div>

      <!-- 列表 -->
      <div v-if="loading" class="mt-4 grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-3">
        <div v-for="i in 6" :key="i" class="h-[150px] animate-pulse rounded-[12px] bg-[var(--bg-subtle)]" />
      </div>

      <div v-else-if="loadError" class="mt-6 rounded-[12px] border border-dashed border-[var(--border-strong)] px-5 py-8">
        <p class="text-[14px] font-semibold text-[var(--text-strong)]">能力库加载失败</p>
        <p class="mt-1 text-[12.5px] text-[var(--text-muted)]">检查网络后重试。</p>
        <Button class="mt-3" @click="load">重试</Button>
      </div>

      <div
        v-else-if="filtered.length > 0"
        class="mt-4 grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-3"
      >
        <CapabilityCard
          v-for="capability in filtered"
          :key="capability.id"
          :capability="capability"
          :selectable="selectMode"
          :selected="selectedIds.has(capability.id)"
          @open="openDetail(capability)"
          @favorite="onFavorite(capability)"
          @delete="askDelete(capability)"
          @toggle-select="toggleSelect(capability.id)"
        />
      </div>

      <EmptyState
        v-else-if="capabilities.length === 0"
        class="mt-4"
        title="还没有记录能力"
        hint="把常用的 MCP、Skill、Function Calling 收进来，写清用途和安装方式，以后不用再翻聊天记录。"
        cta="新建能力"
        @action="openCreate()"
      />
      <EmptyState
        v-else
        class="mt-4"
        variant="filter"
        title="没有匹配的能力"
        hint="换个关键词，或清空类型/状态/标签筛选。"
      />
    </div>

    <CapabilityEditorDialog
      :open="editorOpen"
      :capability="editing"
      :default-type="editorDefaultType"
      @close="editorOpen = false"
      @saved="onSaved"
    />

    <CapabilityDetailDialog
      :open="detailOpen"
      :capability="detailCap"
      :desktop-info="desktopInfo"
      @close="detailOpen = false"
      @edit="editFromDetail"
      @delete="detailCap && askDelete(detailCap)"
      @updated="onSaved"
    />

    <CapabilityImportDialog
      :open="importOpen"
      :existing="capabilities"
      :desktop-info="desktopInfo"
      @close="importOpen = false"
      @imported="load"
    />

    <Dialog
      :open="deleteTarget !== null"
      title="删除能力"
      :width="400"
      @close="deleteTarget = null"
    >
      <p class="text-[13px] leading-relaxed text-[var(--text-muted)]">
        确定删除「{{ deleteTarget?.name }}」？此操作不可撤销。
      </p>
      <template #footer>
        <Button @click="deleteTarget = null">取消</Button>
        <Button variant="danger" :loading="deleting" @click="confirmDelete">删除</Button>
      </template>
    </Dialog>

    <Dialog
      :open="batchDeleteOpen"
      title="删除所选能力"
      :width="400"
      @close="batchDeleteOpen = false"
    >
      <p class="text-[13px] leading-relaxed text-[var(--text-muted)]">
        确定删除选中的 {{ selectedIds.size }} 项？此操作不可撤销。
      </p>
      <template #footer>
        <Button @click="batchDeleteOpen = false">取消</Button>
        <Button variant="danger" :loading="batchDeleting" @click="confirmBatchDelete">
          删除所选
        </Button>
      </template>
    </Dialog>
  </div>
</template>
