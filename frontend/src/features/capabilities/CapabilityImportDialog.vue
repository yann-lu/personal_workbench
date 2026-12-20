<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { FolderOpen, RefreshCw, Sparkles } from 'lucide-vue-next'
import type {
  Capability,
  DesktopInfo,
  ImportCandidate,
  SaveCapabilityRequest,
} from '@/entities/capability/types'
import {
  importCapabilities,
  updateCapability,
} from '@/entities/capability/api'
import { getDesktopBridge } from '@/shared/lib/desktop'
import { parseLocalFiles } from './import-parse'
import { TYPE_META } from './meta'
import Dialog from '@/shared/ui/Dialog.vue'
import Button from '@/shared/ui/Button.vue'
import Tag from '@/shared/ui/Tag.vue'
import { useToastStore } from '@/shared/ui/toast-store'

const props = defineProps<{
  open: boolean
  existing: Capability[]
  desktopInfo: DesktopInfo | null
}>()
const emit = defineEmits<{
  close: []
  imported: []
}>()

const toastStore = useToastStore()
const bridge = getDesktopBridge()

const folderInput = ref<HTMLInputElement | null>(null)
const fileInput = ref<HTMLInputElement | null>(null)
const candidates = ref<ImportCandidate[]>([])
const selected = ref<Set<number>>(new Set())
const loading = ref(false)
const importing = ref(false)
const conflictMode = ref<'skip' | 'overwrite' | 'duplicate'>('skip')
const sourceLabel = ref('')

watch(
  () => props.open,
  (open) => {
    if (open) {
      candidates.value = []
      selected.value = new Set()
      sourceLabel.value = ''
      conflictMode.value = 'skip'
    }
  },
)

const existingByKey = computed(() => {
  const map = new Map<string, Capability>()
  for (const capability of props.existing) {
    map.set(`${capability.type}|${capability.name}`, capability)
  }
  return map
})

function conflictOf(candidate: ImportCandidate): Capability | undefined {
  return existingByKey.value.get(`${candidate.type}|${candidate.name}`)
}

const selectedCandidates = computed(() =>
  candidates.value.filter((_, index) => selected.value.has(index)),
)
const conflictCount = computed(
  () => selectedCandidates.value.filter((candidate) => conflictOf(candidate)).length,
)
const allSelected = computed(
  () => candidates.value.length > 0 && selected.value.size === candidates.value.length,
)

function toggleAll(): void {
  selected.value = allSelected.value
    ? new Set()
    : new Set(candidates.value.map((_, index) => index))
}

function toggleOne(index: number): void {
  const next = new Set(selected.value)
  if (next.has(index)) next.delete(index)
  else next.add(index)
  selected.value = next
}

function triggerFolder(): void {
  folderInput.value?.click()
}

function triggerFiles(): void {
  fileInput.value?.click()
}

async function onFilesPicked(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement
  const files = Array.from(input.files ?? [])
  input.value = ''
  if (files.length === 0) return
  loading.value = true
  try {
    const parsed = await parseLocalFiles(files)
    applyCandidates(parsed, files.length)
  } finally {
    loading.value = false
  }
}

async function scanLocal(): Promise<void> {
  if (!bridge || loading.value) return
  loading.value = true
  try {
    const scanned = await bridge.scan()
    applyCandidates(scanned, scanned.length)
  } catch (error) {
    toastStore.error(error instanceof Error ? error.message : '扫描失败')
  } finally {
    loading.value = false
  }
}

async function scanMagpie(): Promise<void> {
  if (!bridge || loading.value) return
  loading.value = true
  try {
    const scanned = await bridge.scanMagpie()
    applyCandidates(scanned, scanned.length)
    sourceLabel.value = `来自 Magpie：${scanned.length} 项`
  } catch (error) {
    toastStore.error(error instanceof Error ? error.message : '读取 Magpie 配置失败')
  } finally {
    loading.value = false
  }
}

function applyCandidates(items: ImportCandidate[], count: number): void {
  candidates.value = items
  selected.value = new Set(items.map((_, index) => index))
  sourceLabel.value = count > 0 ? `识别到 ${items.length} 项` : ''
  if (count > 0 && items.length === 0) {
    toastStore.info('没有识别到可导入的能力')
  }
}

function toRequest(candidate: ImportCandidate, name?: string): SaveCapabilityRequest {
  return {
    type: candidate.type,
    name: name ?? candidate.name,
    summary: candidate.summary || undefined,
    description: candidate.description || undefined,
    sourceUrl: candidate.sourceUrl || undefined,
    installCommand: candidate.installCommand || undefined,
    content: candidate.content || undefined,
    meta: candidate.meta ?? {},
    tags: candidate.tags ?? [],
    status: 'inbox',
    favorite: false,
    sourcePath: candidate.sourcePath,
  }
}

async function doImport(): Promise<void> {
  if (importing.value || selectedCandidates.value.length === 0) return
  importing.value = true
  try {
    let updated = 0
    const creates: SaveCapabilityRequest[] = []
    for (const candidate of selectedCandidates.value) {
      const existing = conflictOf(candidate)
      if (!existing) {
        creates.push(toRequest(candidate))
        continue
      }
      if (conflictMode.value === 'skip') continue
      if (conflictMode.value === 'overwrite') {
        await updateCapability(existing.id, {
          ...toRequest(candidate),
          status: existing.status,
          favorite: existing.favorite,
          sourcePath: candidate.sourcePath ?? existing.sourcePath ?? undefined,
        })
        updated++
        continue
      }
      // 建副本：加后缀，仍冲突则加序号
      let name = `${candidate.name} (副本)`
      let index = 2
      while (existingByKey.value.has(`${candidate.type}|${name}`)) {
        name = `${candidate.name} (副本 ${index})`
        index++
      }
      creates.push(toRequest(candidate, name))
    }

    let created = 0
    if (creates.length > 0) {
      const result = await importCapabilities(creates)
      created = result.created
    }
    toastStore.success(`导入完成：新增 ${created} 项${updated > 0 ? `，覆盖 ${updated} 项` : ''}`)
    emit('imported')
    emit('close')
  } catch {
    // 拦截器统一提示
  } finally {
    importing.value = false
  }
}
</script>

<template>
  <Dialog :open="open" title="导入能力" :width="720" @close="emit('close')">
    <div class="space-y-4">
      <div class="flex flex-wrap items-center gap-2">
        <Button variant="primary" @click="triggerFolder">
          <FolderOpen :size="14" /> 选择文件夹
        </Button>
        <Button @click="triggerFiles">选择文件</Button>
        <Button v-if="bridge && desktopInfo" :loading="loading" @click="scanLocal">
          <RefreshCw :size="14" /> 扫描本地
        </Button>
        <Button
          v-if="bridge && desktopInfo?.magpieAvailable"
          variant="subtle"
          :loading="loading"
          @click="scanMagpie"
        >
          <Sparkles :size="14" /> 从 Magpie 导入
        </Button>
        <span v-if="sourceLabel" class="text-[11.5px] text-[var(--accent)]">{{ sourceLabel }}</span>
        <span class="text-[11.5px] text-[var(--text-faint)]">
          支持 SKILL.md、mcpServers JSON、function schema
        </span>
      </div>

      <input
        ref="folderInput"
        type="file"
        webkitdirectory
        multiple
        class="hidden"
        @change="onFilesPicked"
      />
      <input
        ref="fileInput"
        type="file"
        multiple
        accept=".md,.json,.yaml,.yml"
        class="hidden"
        @change="onFilesPicked"
      />

      <div v-if="loading" class="py-8 text-center text-[13px] text-[var(--text-muted)]">解析中…</div>

      <template v-else-if="candidates.length > 0">
        <div class="flex items-center gap-3 text-[12px] text-[var(--text-muted)]">
          <label class="flex cursor-pointer items-center gap-1.5">
            <input
              type="checkbox"
              class="accent-[var(--accent)]"
              :checked="allSelected"
              @change="toggleAll"
            />
            全选
          </label>
          <span>{{ selectedCandidates.length }} / {{ candidates.length }} 项</span>
          <span v-if="conflictCount > 0" class="text-[var(--warning)]">其中 {{ conflictCount }} 项同名已存在</span>
          <select
            v-if="conflictCount > 0"
            v-model="conflictMode"
            class="ml-auto h-8 rounded-[8px] border border-[var(--control-border)] bg-[var(--bg-surface)] px-2 text-[12px] outline-none"
          >
            <option value="skip">冲突：跳过</option>
            <option value="overwrite">冲突：覆盖</option>
            <option value="duplicate">冲突：建副本</option>
          </select>
        </div>

        <div class="max-h-[42vh] space-y-1 overflow-y-auto pr-1">
          <label
            v-for="(candidate, index) in candidates"
            :key="`${candidate.type}-${candidate.name}-${index}`"
            class="flex cursor-pointer items-start gap-2.5 rounded-[8px] border border-transparent px-2 py-1.5 hover:bg-[var(--bg-hover)]"
          >
            <input
              type="checkbox"
              class="mt-0.5 accent-[var(--accent)]"
              :checked="selected.has(index)"
              @change="toggleOne(index)"
            />
            <Tag :color="TYPE_META[candidate.type].color" :label="TYPE_META[candidate.type].label" />
            <span class="min-w-0 flex-1">
              <span class="block truncate text-[13px] font-medium text-[var(--text-strong)]">
                {{ candidate.name }}
              </span>
              <span class="block truncate text-[11.5px] text-[var(--text-faint)]">
                {{ candidate.summary || candidate.sourcePath || '—' }}
              </span>
            </span>
            <span
              v-if="conflictOf(candidate)"
              class="shrink-0 rounded-[5px] bg-[var(--tag-amber-soft)] px-1.5 py-0.5 text-[11px] text-[var(--tag-amber-text)]"
            >
              已存在
            </span>
          </label>
        </div>
      </template>

      <div v-else class="rounded-[10px] border border-dashed border-[var(--border-strong)] px-4 py-8 text-center">
        <p class="text-[13px] font-medium text-[var(--text-strong)]">还没有选择来源</p>
        <p class="mt-1 text-[12px] leading-relaxed text-[var(--text-muted)]">
          选择本地文件夹，或使用 Mac 桌面版扫描预设目录（~/.agents/skills、~/.claude 等）。
        </p>
      </div>
    </div>

    <template #footer>
      <Button @click="emit('close')">取消</Button>
      <Button
        variant="primary"
        :loading="importing"
        :disabled="selectedCandidates.length === 0"
        @click="doImport"
      >
        {{ `导入 ${selectedCandidates.length} 项` }}
      </Button>
    </template>
  </Dialog>
</template>
