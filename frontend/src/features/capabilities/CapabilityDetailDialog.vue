<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { format, parseISO } from 'date-fns'
import { Copy, Download, ExternalLink, Pencil, Star, Trash2 } from 'lucide-vue-next'
import type { Capability, DesktopInfo, InstallResult } from '@/entities/capability/types'
import { markCapabilityInstalled, toggleCapabilityFavorite } from '@/entities/capability/api'
import { getDesktopBridge } from '@/shared/lib/desktop'
import { renderMarkdown } from '@/shared/lib/markdown'
import Tag from '@/shared/ui/Tag.vue'
import Button from '@/shared/ui/Button.vue'
import Dialog from '@/shared/ui/Dialog.vue'
import { useToastStore } from '@/shared/ui/toast-store'
import { STATUS_META, TYPE_META } from './meta'

const props = defineProps<{
  open: boolean
  capability: Capability | null
  desktopInfo: DesktopInfo | null
}>()
const emit = defineEmits<{
  close: []
  edit: []
  delete: []
  updated: [capability: Capability]
}>()

const toastStore = useToastStore()
const bridge = getDesktopBridge()

const typeMeta = computed(() => (props.capability ? TYPE_META[props.capability.type] : null))
const statusMeta = computed(() => (props.capability ? STATUS_META[props.capability.status] : null))
const descriptionHtml = computed(() =>
  props.capability?.description ? renderMarkdown(props.capability.description) : '',
)

/** 正文模式：预览（Markdown/JSON 高亮）或源码 */
const contentMode = ref<'preview' | 'source'>('preview')
watch(
  () => [props.open, props.capability?.id],
  () => {
    contentMode.value = 'preview'
  },
)

const contentLabel = computed(() => {
  if (!props.capability) return ''
  if (props.capability.type === 'skill') return 'SKILL.md'
  if (props.capability.type === 'mcp') return '服务器配置'
  return 'Function Schema'
})

/** 用足够的反引号包住内容，避免正文里已有代码围栏时破坏渲染 */
function codeBlock(language: string, text: string): string {
  const run = text.match(/`{3,}/g)?.reduce((max, item) => Math.max(max, item.length), 0) ?? 0
  const fence = '`'.repeat(Math.max(3, run + 1))
  return `${fence}${language}\n${text}\n${fence}`
}

const contentHtml = computed(() => {
  const cap = props.capability
  if (!cap?.content) return ''
  if (cap.type === 'skill') return renderMarkdown(cap.content)
  return renderMarkdown(codeBlock('json', cap.content))
})

const installCommandHtml = computed(() => {
  const command = props.capability?.installCommand
  return command ? renderMarkdown(codeBlock('bash', command)) : ''
})
const metaLabels: Record<string, string> = {
  transport: '传输方式',
  command: '启动命令',
  url: 'URL',
  tools: '工具',
  trigger: '触发场景',
  installPath: '安装路径',
  provider: '提供方',
  signature: '函数签名',
}
const metaEntries = computed(() => {
  const meta = props.capability?.meta ?? {}
  return Object.entries(meta)
    .filter(([, value]) => {
      if (value === null || value === undefined || value === '') return false
      if (Array.isArray(value) && value.length === 0) return false
      return true
    })
    .map(([key, value]) => [
      metaLabels[key] ?? key,
      Array.isArray(value) ? value.map(String).join(', ') : String(value),
    ])
})
const lastInstalled = computed(() => {
  const value = props.capability?.lastInstalledAt
  if (!value) return ''
  try {
    return format(parseISO(value), 'yyyy-MM-dd HH:mm')
  } catch {
    return value
  }
})
const canInstall = computed(() => {
  if (!props.capability) return false
  return Boolean(props.capability.content) || Boolean(props.capability.sourcePath)
})
const installTargets = computed(() =>
  (props.desktopInfo?.targets ?? []).filter((target) =>
    props.capability ? target.types.includes(props.capability.type) : false,
  ),
)

async function copyText(text: string, label: string): Promise<void> {
  if (!text) return
  try {
    await navigator.clipboard.writeText(text)
    toastStore.success(`${label}已复制`)
  } catch {
    toastStore.error('复制失败，请手动选择复制')
  }
}

function download(): void {
  const cap = props.capability
  if (!cap) return
  const text = cap.content || cap.installCommand
  if (!text) {
    toastStore.error('还没有可下载的内容')
    return
  }
  const filename =
    cap.type === 'skill' ? 'SKILL.md' : cap.type === 'mcp' ? `${cap.name}.mcp.json` : `${cap.name}.json`
  const url = URL.createObjectURL(new Blob([text], { type: 'text/plain;charset=utf-8' }))
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  a.click()
  URL.revokeObjectURL(url)
  toastStore.success('已下载')
}

async function toggleFavorite(): Promise<void> {
  const cap = props.capability
  if (!cap) return
  try {
    emit('updated', await toggleCapabilityFavorite(cap.id))
  } catch {
    // 拦截器统一提示
  }
}

/* ---------- 安装到本地 ---------- */
const installOpen = ref(false)
const targetKey = ref('')
const previewLoading = ref(false)
const installing = ref(false)
const previewResult = ref<InstallResult | null>(null)

function openInstall(): void {
  if (!bridge || installTargets.value.length === 0) {
    toastStore.info('当前是网页版，无法写入本机；请复制配置或下载文件')
    return
  }
  targetKey.value = installTargets.value[0]!.key
  previewResult.value = null
  installOpen.value = true
}

function payload(dryRun: boolean) {
  const cap = props.capability!
  return {
    type: cap.type,
    name: cap.name,
    content: cap.content,
    targetKey: targetKey.value,
    sourcePath: cap.sourcePath,
    dryRun,
  }
}

async function previewInstall(): Promise<void> {
  if (!bridge || !props.capability || previewLoading.value) return
  previewLoading.value = true
  try {
    previewResult.value = await bridge.install(payload(true))
  } catch (error) {
    toastStore.error(error instanceof Error ? error.message : '预览失败')
  } finally {
    previewLoading.value = false
  }
}

async function confirmInstall(): Promise<void> {
  if (!bridge || !props.capability || installing.value) return
  installing.value = true
  try {
    const result = await bridge.install(payload(false))
    if (!result.written) return
    const cap = props.capability
    const updated = await markCapabilityInstalled(cap.id, targetKey.value)
    emit('updated', updated)
    installOpen.value = false
    toastStore.success(
      `已安装到 ${result.targetPath}`,
      result.backupPaths.length > 0 ? '已备份原文件' : undefined,
    )
  } catch (error) {
    toastStore.error(error instanceof Error ? error.message : '安装失败')
  } finally {
    installing.value = false
  }
}
</script>

<template>
  <Dialog :open="open && capability !== null" :width="980" @close="emit('close')">
    <template #header>
      <div v-if="capability" class="flex min-w-0 flex-1 items-start gap-3">
        <div class="min-w-0 flex-1">
          <div class="flex items-center gap-2">
            <Tag v-if="typeMeta" :color="typeMeta.color" :label="typeMeta.label" />
            <span
              v-if="statusMeta"
              class="inline-flex items-center gap-1 text-[11.5px] text-[var(--text-muted)]"
            >
              <span
                class="h-1.5 w-1.5 rounded-full"
                :style="{ background: `var(--tag-${statusMeta.color}-dot)` }"
              />
              {{ statusMeta.label }}
            </span>
          </div>
          <h2 class="mt-2 truncate text-[20px] font-bold leading-tight text-[var(--text-strong)]">
            {{ capability.name }}
          </h2>
          <p
            v-if="capability.summary"
            class="mt-1 text-[13px] leading-relaxed text-[var(--text-muted)]"
          >
            {{ capability.summary }}
          </p>
        </div>
        <button
          class="rounded-[6px] p-1.5 transition-colors hover:bg-[var(--bg-hover)]"
          :aria-label="capability.favorite ? '取消收藏' : '收藏'"
          @click="toggleFavorite"
        >
          <Star
            :size="18"
            :class="capability.favorite ? 'fill-[var(--warning)] text-[var(--warning)]' : 'text-[var(--text-faint)]'"
          />
        </button>
      </div>
    </template>

    <div
      v-if="capability"
      class="grid max-h-[70vh] grid-cols-1 gap-6 overflow-y-auto pr-1 lg:grid-cols-[minmax(0,1fr)_280px]"
    >
      <!-- 左：笔记与正文 -->
      <div class="min-w-0 space-y-6">
        <section v-if="capability.description">
          <h3 class="mb-2 text-[12px] font-semibold text-[var(--text-muted)]">使用笔记</h3>
          <div
            class="md-body rounded-[10px] border border-[var(--border)] bg-[var(--bg-surface)] px-4 py-3"
            v-html="descriptionHtml"
          />
        </section>

        <section v-if="capability.content">
          <div class="mb-2 flex flex-wrap items-center gap-2">
            <h3 class="text-[12px] font-semibold text-[var(--text-muted)]">{{ contentLabel }}</h3>
            <div class="ml-auto flex items-center gap-0.5 rounded-[7px] bg-[var(--bg-subtle)] p-0.5">
              <button
                class="rounded-[6px] px-2 py-1 text-[11.5px] transition-colors"
                :class="contentMode === 'preview' ? 'bg-[var(--bg-surface)] font-semibold text-[var(--text-strong)] shadow-[var(--shadow-soft)]' : 'text-[var(--text-muted)]'"
                @click="contentMode = 'preview'"
              >
                预览
              </button>
              <button
                class="rounded-[6px] px-2 py-1 text-[11.5px] transition-colors"
                :class="contentMode === 'source' ? 'bg-[var(--bg-surface)] font-semibold text-[var(--text-strong)] shadow-[var(--shadow-soft)]' : 'text-[var(--text-muted)]'"
                @click="contentMode = 'source'"
              >
                源码
              </button>
            </div>
            <button
              class="inline-flex items-center gap-1 text-[11.5px] text-[var(--accent)] hover:underline"
              @click="copyText(capability.content, '内容')"
            >
              <Copy :size="12" /> 复制
            </button>
          </div>
          <div
            v-if="contentMode === 'preview'"
            class="md-body max-h-[440px] overflow-y-auto rounded-[10px] border border-[var(--border)] bg-[var(--bg-subtle)] px-4 py-3"
            v-html="contentHtml"
          />
          <pre
            v-else
            class="max-h-[440px] overflow-auto rounded-[10px] border border-[var(--border)] bg-[var(--bg-subtle)] p-4 font-mono text-[11.5px] leading-relaxed text-[var(--text)]"
          >{{ capability.content }}</pre>
        </section>

        <section
          v-if="!capability.description && !capability.content"
          class="rounded-[10px] border border-dashed border-[var(--border-strong)] px-4 py-6 text-[12.5px] text-[var(--text-muted)]"
        >
          还没有正文内容，点下方「编辑」补充。
        </section>
      </div>

      <!-- 右：元信息 -->
      <aside class="min-w-0 space-y-5">
        <section v-if="metaEntries.length > 0">
          <h3 class="mb-1.5 text-[12px] font-semibold text-[var(--text-muted)]">类型参数</h3>
          <dl class="space-y-1.5 text-[12.5px]">
            <div v-for="[label, value] in metaEntries" :key="label" class="flex gap-3">
              <dt class="w-[64px] shrink-0 text-[var(--text-faint)]">{{ label }}</dt>
              <dd class="min-w-0 break-all text-[var(--text)]">{{ value }}</dd>
            </div>
          </dl>
        </section>

        <section v-if="capability.sourceUrl">
          <h3 class="mb-1.5 text-[12px] font-semibold text-[var(--text-muted)]">来源</h3>
          <a
            :href="capability.sourceUrl"
            target="_blank"
            rel="noopener noreferrer"
            class="inline-flex max-w-full items-center gap-1 text-[12.5px] text-[var(--accent)] hover:underline"
          >
            <span class="truncate">{{ capability.sourceUrl }}</span>
            <ExternalLink :size="12" class="shrink-0" />
          </a>
        </section>

        <section v-if="capability.installCommand">
          <div class="mb-1.5 flex items-center">
            <h3 class="text-[12px] font-semibold text-[var(--text-muted)]">安装命令</h3>
            <button
              class="ml-auto inline-flex items-center gap-1 text-[11.5px] text-[var(--accent)] hover:underline"
              @click="copyText(capability.installCommand, '安装命令')"
            >
              <Copy :size="12" /> 复制
            </button>
          </div>
          <div
            class="md-body max-h-[180px] overflow-auto rounded-[8px] bg-[var(--bg-subtle)] px-3 py-2"
            v-html="installCommandHtml"
          />
        </section>

        <section v-if="capability.tags.length > 0">
          <h3 class="mb-1.5 text-[12px] font-semibold text-[var(--text-muted)]">标签</h3>
          <div class="flex flex-wrap gap-1.5">
            <span
              v-for="tag in capability.tags"
              :key="tag"
              class="rounded-[5px] bg-[var(--bg-subtle)] px-1.5 py-0.5 text-[11.5px] text-[var(--text-muted)]"
            >
              #{{ tag }}
            </span>
          </div>
        </section>

        <section class="space-y-1 border-t border-[var(--border)] pt-3 text-[11.5px] text-[var(--text-faint)]">
          <p v-if="capability.sourcePath">导入来源：{{ capability.sourcePath }}</p>
          <p v-if="lastInstalled">最近安装：{{ lastInstalled }} → {{ capability.lastInstallTarget }}</p>
          <p v-if="!bridge">网页版无法直接写入本机，可复制配置或下载文件。</p>
        </section>
      </aside>
    </div>

    <template #footer>
      <div class="flex w-full flex-wrap items-center gap-2">
        <Button v-if="bridge" variant="primary" :disabled="!canInstall" @click="openInstall">
          安装到本地
        </Button>
        <Button
          v-else
          variant="primary"
          @click="copyText(capability?.content || capability?.installCommand || '', '配置')"
        >
          复制配置
        </Button>
        <Button @click="download">
          <Download :size="14" /> 下载
        </Button>
        <span class="flex-1" />
        <Button variant="ghost" @click="emit('edit')">
          <Pencil :size="14" /> 编辑
        </Button>
        <Button variant="ghost" class="text-[var(--danger)]" @click="emit('delete')">
          <Trash2 :size="14" /> 删除
        </Button>
      </div>
    </template>
  </Dialog>

  <!-- 安装预览 -->
  <Dialog :open="installOpen" title="安装到本地" :width="560" @close="installOpen = false">
    <div class="space-y-3">
      <div>
        <label class="mb-1.5 block text-[12px] font-semibold text-[var(--text-muted)]">安装目标</label>
        <select
          v-model="targetKey"
          class="h-9 w-full rounded-[8px] border border-[var(--control-border)] bg-[var(--bg-surface)] px-2.5 text-[13px] outline-none focus:border-[var(--accent)]"
          @change="previewResult = null"
        >
          <option v-for="target in installTargets" :key="target.key" :value="target.key">
            {{ target.name }} · {{ target.path }}
          </option>
        </select>
      </div>
      <pre
        v-if="previewResult"
        class="max-h-[260px] overflow-auto rounded-[8px] bg-[var(--bg-subtle)] p-2.5 font-mono text-[11.5px] leading-relaxed"
      >{{ previewResult.preview }}</pre>
      <p v-else class="text-[12px] text-[var(--text-muted)]">先点「预览」确认将写入的文件与内容。</p>
      <p v-if="previewResult" class="text-[11.5px] text-[var(--text-faint)]">
        目标：{{ previewResult.targetPath }}
        <template v-if="previewResult.backupPaths.length > 0">
          · 将备份 {{ previewResult.backupPaths.length }} 个文件
        </template>
      </p>
    </div>
    <template #footer>
      <Button @click="installOpen = false">取消</Button>
      <Button :loading="previewLoading" @click="previewInstall">预览</Button>
      <Button variant="primary" :loading="installing" :disabled="!previewResult" @click="confirmInstall">
        确认安装
      </Button>
    </template>
  </Dialog>
</template>
