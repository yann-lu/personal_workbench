<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { Capability, CapabilityStatus, CapabilityType, SaveCapabilityRequest } from '@/entities/capability/types'
import { createCapability, updateCapability } from '@/entities/capability/api'
import { renderMarkdown } from '@/shared/lib/markdown'
import Dialog from '@/shared/ui/Dialog.vue'
import Input from '@/shared/ui/Input.vue'
import Button from '@/shared/ui/Button.vue'
import { useToastStore } from '@/shared/ui/toast-store'
import { STATUS_META, STATUS_OPTIONS, TYPE_META, TYPE_OPTIONS } from './meta'

const props = defineProps<{
  open: boolean
  capability: Capability | null
  defaultType?: CapabilityType
}>()
const emit = defineEmits<{
  close: []
  saved: [capability: Capability]
}>()

const toastStore = useToastStore()

const type = ref<CapabilityType>('mcp')
const name = ref('')
const summary = ref('')
const description = ref('')
const sourceUrl = ref('')
const installCommand = ref('')
const content = ref('')
const tagsText = ref('')
const status = ref<CapabilityStatus>('inbox')
const favorite = ref(false)
const descriptionPreview = ref(false)
const saving = ref(false)

const mcpTransport = ref('stdio')
const mcpCommand = ref('')
const mcpUrl = ref('')
const mcpTools = ref('')
const skillTrigger = ref('')
const skillPath = ref('')
const functionProvider = ref('')
const functionSignature = ref('')

const isEdit = computed(() => props.capability !== null)
const contentLabel = computed(() => {
  if (type.value === 'mcp') return 'MCP 服务器配置（JSON）'
  if (type.value === 'skill') return 'SKILL.md 正文'
  return 'Function Schema（JSON）'
})
const descriptionHtml = computed(() => renderMarkdown(description.value))

const textareaCls =
  'w-full rounded-[8px] border border-[var(--control-border)] bg-[var(--bg-surface)] px-3 py-2 text-[13px] leading-relaxed transition-all placeholder:text-[var(--text-faint)] hover:border-[var(--border-strong)] focus:border-[var(--accent)] focus:shadow-[0_0_0_3px_var(--accent-soft)] outline-none'
const monoCls = `${textareaCls} font-mono text-[12px]`

watch(
  () => props.open,
  (open) => {
    if (open) reset()
  },
  { immediate: true },
)

function reset(): void {
  const cap = props.capability
  type.value = cap?.type ?? props.defaultType ?? 'mcp'
  name.value = cap?.name ?? ''
  summary.value = cap?.summary ?? ''
  description.value = cap?.description ?? ''
  sourceUrl.value = cap?.sourceUrl ?? ''
  installCommand.value = cap?.installCommand ?? ''
  content.value = cap?.content ?? ''
  tagsText.value = cap?.tags.join(', ') ?? ''
  status.value = cap?.status ?? 'inbox'
  favorite.value = cap?.favorite ?? false
  descriptionPreview.value = false
  const meta = cap?.meta ?? {}
  mcpTransport.value = typeof meta.transport === 'string' ? meta.transport : 'stdio'
  mcpCommand.value = typeof meta.command === 'string' ? meta.command : ''
  mcpUrl.value = typeof meta.url === 'string' ? meta.url : ''
  mcpTools.value = Array.isArray(meta.tools) ? meta.tools.map(String).join(', ') : ''
  skillTrigger.value = typeof meta.trigger === 'string' ? meta.trigger : ''
  skillPath.value = typeof meta.installPath === 'string' ? meta.installPath : ''
  functionProvider.value = typeof meta.provider === 'string' ? meta.provider : ''
  functionSignature.value = typeof meta.signature === 'string' ? meta.signature : ''
}

function splitList(text: string): string[] {
  return text
    .split(',')
    .map((item) => item.trim())
    .filter((item) => item.length > 0)
}

function buildMeta(): Record<string, unknown> {
  const meta: Record<string, unknown> = {}
  if (type.value === 'mcp') {
    if (mcpTransport.value) meta.transport = mcpTransport.value
    if (mcpCommand.value.trim()) meta.command = mcpCommand.value.trim()
    if (mcpUrl.value.trim()) meta.url = mcpUrl.value.trim()
    const tools = splitList(mcpTools.value)
    if (tools.length > 0) meta.tools = tools
  } else if (type.value === 'skill') {
    if (skillTrigger.value.trim()) meta.trigger = skillTrigger.value.trim()
    if (skillPath.value.trim()) meta.installPath = skillPath.value.trim()
  } else {
    if (functionProvider.value.trim()) meta.provider = functionProvider.value.trim()
    if (functionSignature.value.trim()) meta.signature = functionSignature.value.trim()
  }
  return meta
}

async function save(): Promise<void> {
  if (saving.value) return
  const trimmedName = name.value.trim()
  if (!trimmedName) {
    toastStore.error('名称不能为空')
    return
  }
  const payload: SaveCapabilityRequest = {
    type: type.value,
    name: trimmedName,
    summary: summary.value.trim() || undefined,
    description: description.value.trim() || undefined,
    sourceUrl: sourceUrl.value.trim() || undefined,
    installCommand: installCommand.value.trim() || undefined,
    content: content.value.trim() || undefined,
    meta: buildMeta(),
    tags: splitList(tagsText.value),
    status: status.value,
    favorite: favorite.value,
    sourcePath: props.capability?.sourcePath ?? undefined,
  }
  saving.value = true
  try {
    const saved = props.capability
      ? await updateCapability(props.capability.id, payload)
      : await createCapability(payload)
    toastStore.success(isEdit.value ? '已保存' : '已创建')
    emit('saved', saved)
    emit('close')
  } catch {
    // 拦截器统一提示
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <Dialog :open="open" :title="isEdit ? '编辑能力' : '新建能力'" :width="680" @close="emit('close')">
    <div class="max-h-[70vh] space-y-4 overflow-y-auto pr-1">
      <!-- 类型 -->
      <div>
        <label class="mb-1.5 block text-[12px] font-semibold text-[var(--text-muted)]">类型</label>
        <div class="flex gap-2">
          <button
            v-for="option in TYPE_OPTIONS"
            :key="option"
            class="h-8 rounded-[8px] border px-3 text-[12.5px] font-medium transition-colors"
            :class="
              type === option
                ? 'border-[var(--accent)] bg-[var(--accent-soft)] text-[var(--accent)]'
                : 'border-[var(--control-border)] text-[var(--text-muted)] hover:bg-[var(--bg-hover)]'
            "
            @click="type = option"
          >
            {{ TYPE_META[option].label }}
          </button>
        </div>
      </div>

      <div class="grid grid-cols-2 gap-3">
        <div>
          <label class="mb-1.5 block text-[12px] font-semibold text-[var(--text-muted)]">名称 *</label>
          <Input v-model="name" placeholder="如 github / defuddle" />
        </div>
        <div>
          <label class="mb-1.5 block text-[12px] font-semibold text-[var(--text-muted)]">一句话用途</label>
          <Input v-model="summary" placeholder="如 仓库与 Issue 操作" />
        </div>
      </div>

      <div class="grid grid-cols-2 gap-3">
        <div>
          <label class="mb-1.5 block text-[12px] font-semibold text-[var(--text-muted)]">标签</label>
          <Input v-model="tagsText" placeholder="逗号分隔，如 GitHub, 搜索" />
        </div>
        <div>
          <label class="mb-1.5 block text-[12px] font-semibold text-[var(--text-muted)]">状态</label>
          <select
            v-model="status"
            class="h-9 w-full rounded-[8px] border border-[var(--control-border)] bg-[var(--bg-surface)] px-2.5 text-[13px] outline-none focus:border-[var(--accent)]"
          >
            <option v-for="option in STATUS_OPTIONS" :key="option" :value="option">
              {{ STATUS_META[option].label }}
            </option>
          </select>
        </div>
      </div>

      <div>
        <label class="mb-1.5 block text-[12px] font-semibold text-[var(--text-muted)]">来源链接</label>
        <Input v-model="sourceUrl" placeholder="https://github.com/..." />
      </div>

      <div>
        <label class="mb-1.5 block text-[12px] font-semibold text-[var(--text-muted)]">安装命令 / 配置片段</label>
        <textarea
          v-model="installCommand"
          :class="monoCls"
          rows="2"
          placeholder="只展示与复制，不会执行"
        />
      </div>

      <div>
        <label class="mb-1.5 block text-[12px] font-semibold text-[var(--text-muted)]">{{ contentLabel }}</label>
        <textarea
          v-model="content"
          :class="monoCls"
          rows="6"
          placeholder="安装到本地时写入的内容"
        />
      </div>

      <!-- 类型参数 -->
      <div class="rounded-[10px] border border-[var(--border)] bg-[var(--bg-subtle)] p-3">
        <p class="mb-2 text-[12px] font-semibold text-[var(--text-muted)]">类型参数</p>
        <div v-if="type === 'mcp'" class="grid grid-cols-2 gap-3">
          <div>
            <label class="mb-1 block text-[11.5px] text-[var(--text-faint)]">传输方式</label>
            <select
              v-model="mcpTransport"
              class="h-8 w-full rounded-[8px] border border-[var(--control-border)] bg-[var(--bg-surface)] px-2 text-[12.5px] outline-none"
            >
              <option value="stdio">stdio</option>
              <option value="sse">sse</option>
              <option value="http">http</option>
            </select>
          </div>
          <div>
            <label class="mb-1 block text-[11.5px] text-[var(--text-faint)]">启动命令</label>
            <Input v-model="mcpCommand" placeholder="npx -y ..." />
          </div>
          <div>
            <label class="mb-1 block text-[11.5px] text-[var(--text-faint)]">URL</label>
            <Input v-model="mcpUrl" placeholder="https://..." />
          </div>
          <div>
            <label class="mb-1 block text-[11.5px] text-[var(--text-faint)]">工具列表</label>
            <Input v-model="mcpTools" placeholder="逗号分隔" />
          </div>
        </div>
        <div v-else-if="type === 'skill'" class="grid grid-cols-2 gap-3">
          <div>
            <label class="mb-1 block text-[11.5px] text-[var(--text-faint)]">触发方式 / 场景</label>
            <Input v-model="skillTrigger" placeholder="如 网页正文提取" />
          </div>
          <div>
            <label class="mb-1 block text-[11.5px] text-[var(--text-faint)]">安装路径</label>
            <Input v-model="skillPath" placeholder="~/.agents/skills/xxx" />
          </div>
        </div>
        <div v-else class="grid grid-cols-2 gap-3">
          <div>
            <label class="mb-1 block text-[11.5px] text-[var(--text-faint)]">提供方</label>
            <Input v-model="functionProvider" placeholder="如 OpenAI / Anthropic" />
          </div>
          <div>
            <label class="mb-1 block text-[11.5px] text-[var(--text-faint)]">函数签名</label>
            <Input v-model="functionSignature" placeholder="如 web_search(query)" />
          </div>
        </div>
      </div>

      <!-- 使用笔记 -->
      <div>
        <div class="mb-1.5 flex items-center">
          <label class="text-[12px] font-semibold text-[var(--text-muted)]">使用笔记（Markdown）</label>
          <button
            class="ml-auto text-[11.5px] font-medium text-[var(--accent)] hover:underline"
            @click="descriptionPreview = !descriptionPreview"
          >
            {{ descriptionPreview ? '继续编辑' : '预览' }}
          </button>
        </div>
        <div
          v-if="descriptionPreview"
          class="md-body min-h-[100px] rounded-[8px] border border-[var(--border)] bg-[var(--bg-subtle)] px-3 py-2 text-[13px]"
          v-html="descriptionHtml"
        />
        <textarea
          v-else
          v-model="description"
          :class="textareaCls"
          rows="5"
          placeholder="怎么用、踩过什么坑、常用示例…"
        />
      </div>

      <p v-if="capability?.sourcePath" class="text-[11.5px] text-[var(--text-faint)]">
        导入来源：{{ capability.sourcePath }}
      </p>

      <label class="flex cursor-pointer items-center gap-2 text-[12.5px] text-[var(--text)]">
        <input v-model="favorite" type="checkbox" class="accent-[var(--accent)]" />
        收藏（列表置顶）
      </label>
    </div>

    <template #footer>
      <Button @click="emit('close')">取消</Button>
      <Button variant="primary" :loading="saving" @click="save">保存</Button>
    </template>
  </Dialog>
</template>
