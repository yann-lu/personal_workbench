<script setup lang="ts">
import { computed, nextTick, ref } from 'vue'
import {
  Bold,
  Code,
  Code2,
  Eye,
  Heading,
  Image as ImageIcon,
  Italic,
  List,
  ListChecks,
  Minus,
  PencilLine,
  Quote,
  Table,
} from 'lucide-vue-next'
import { renderMarkdown } from '@/shared/lib/markdown'
import { taskApi } from '@/entities/task/api'
import { useToastStore } from '@/shared/ui/toast-store'

const props = defineProps<{ markdown: string }>()
const emit = defineEmits<{
  change: [markdown: string]
}>()

const toastStore = useToastStore()
const textareaRef = ref<HTMLTextAreaElement | null>(null)
const previewRef = ref<HTMLElement | null>(null)
const mode = ref<'edit' | 'split' | 'preview'>('preview')
const source = ref(props.markdown)
const slashOpen = ref(false)
const slashIndex = ref(0)
const slashAt = ref<{ start: number; end: number }>({ start: 0, end: 0 })
const uploads = ref<{ id: number; percent: number }[]>([])
let uploadSeq = 0

interface SlashItem {
  key: string
  label: string
  icon: unknown
  snippet: string
}
const slashItems: SlashItem[] = [
  { key: 'h1', label: '一级标题', icon: Heading, snippet: '# ' },
  { key: 'h2', label: '二级标题', icon: Heading, snippet: '## ' },
  { key: 'h3', label: '三级标题', icon: Heading, snippet: '### ' },
  { key: 'todo', label: '待办列表', icon: ListChecks, snippet: '- [ ] ' },
  { key: 'list', label: '无序列表', icon: List, snippet: '- ' },
  { key: 'ol', label: '有序列表', icon: List, snippet: '1. ' },
  { key: 'code', label: '代码块', icon: Code2, snippet: '```\n\n```' },
  { key: 'quote', label: '引用', icon: Quote, snippet: '> ' },
  { key: 'image', label: '图片', icon: ImageIcon, snippet: '![]()' },
  { key: 'table', label: '表格', icon: Table, snippet: '| 列1 | 列2 |\n| --- | --- |\n|  |  |' },
  { key: 'divider', label: '分割线', icon: Minus, snippet: '---' },
]

function emitChange() {
  emit('change', source.value)
}

function update(value: string) {
  source.value = value
  emitChange()
}

/* ---------- slash menu ---------- */
function detectSlash(): boolean {
  const ta = textareaRef.value
  if (!ta) return false
  const pos = ta.selectionStart
  const before = source.value.slice(0, pos)
  const lineStart = before.lastIndexOf('\n') + 1
  const linePrefix = before.slice(lineStart)
  const m = /(^|\s)\/([\u4e00-\u9fa5\w]*)$/.exec(linePrefix)
  if (m && linePrefix.replace(/^\s+/, '').startsWith('/')) {
    slashAt.value = { start: lineStart + linePrefix.lastIndexOf('/'), end: pos }
    slashIndex.value = 0
    slashOpen.value = true
    return true
  }
  slashOpen.value = false
  return false
}

function applySlash(item: SlashItem) {
  const ta = textareaRef.value
  slashOpen.value = false
  if (!ta) return
  const pos = ta.selectionStart
  const lineStart = source.value.lastIndexOf('\n', pos - 1) + 1
  const before = source.value.slice(0, lineStart)
  const after = source.value.slice(pos)
  const insert = item.snippet.endsWith('\n') ? item.snippet : `${item.snippet}`
  const next = `${before}${insert}${after.startsWith('\n') || after.length === 0 ? after : `\n${after}`}`
  update(next)
  nextTick(() => {
    ta.focus()
    const caret = before.length + insert.length
    ta.setSelectionRange(caret, caret)
  })
}

function onSlashKeydown(e: KeyboardEvent) {
  if (slashOpen.value) {
    if (e.key === 'ArrowDown') {
      e.preventDefault()
      slashIndex.value = (slashIndex.value + 1) % slashItems.length
      return
    }
    if (e.key === 'ArrowUp') {
      e.preventDefault()
      slashIndex.value = (slashIndex.value - 1 + slashItems.length) % slashItems.length
      return
    }
    if (e.key === 'Enter' || e.key === 'Tab') {
      e.preventDefault()
      applySlash(slashItems[slashIndex.value])
      return
    }
    if (e.key === 'Escape') {
      slashOpen.value = false
      return
    }
  }
  if (e.key === 'Tab') {
    e.preventDefault()
    insertAtCaret(e.shiftKey ? '\u0000' : '  ', e.shiftKey)
  }
  if ((e.metaKey || e.ctrlKey) && e.key === 'b') {
    e.preventDefault()
    wrapSelection('**', '**')
  }
  if ((e.metaKey || e.ctrlKey) && e.key === 'i') {
    e.preventDefault()
    wrapSelection('*', '*')
  }
}

function insertAtCaret(text: string, outdent = false) {
  const ta = textareaRef.value
  if (!ta) return
  if (outdent) {
    const pos = ta.selectionStart
    const lineStart = source.value.lastIndexOf('\n', pos - 1) + 1
    if (source.value.slice(lineStart, lineStart + 2) === '  ') {
      source.value = source.value.slice(0, lineStart) + source.value.slice(lineStart + 2)
      update(source.value)
    }
    return
  }
  const start = ta.selectionStart
  const end = ta.selectionEnd
  const next = source.value.slice(0, start) + text + source.value.slice(end)
  update(next)
  nextTick(() => ta.setSelectionRange(start + text.length, start + text.length))
}

function wrapSelection(left: string, right: string) {
  const ta = textareaRef.value
  if (!ta) return
  const start = ta.selectionStart
  const end = ta.selectionEnd
  const selected = source.value.slice(start, end) || '文字'
  const next = source.value.slice(0, start) + left + selected + right + source.value.slice(end)
  update(next)
}

/* ---------- toolbar ---------- */
function prefixLines(prefix: string) {
  const ta = textareaRef.value
  if (!ta) return
  const start = ta.selectionStart
  const lineStart = source.value.lastIndexOf('\n', start - 1) + 1
  insertAtCaretAt(lineStart, prefix)
}
function insertAtCaretAt(pos: number, text: string) {
  update(source.value.slice(0, pos) + text + source.value.slice(pos))
  nextTick(() => textareaRef.value?.setSelectionRange(pos + text.length, pos + text.length))
}

/* ---------- upload ---------- */
async function handleFiles(files: File[]) {
  const images = files.filter((f) => f.type.startsWith('image/'))
  for (const file of images) {
    const id = ++uploadSeq
    uploads.value.push({ id, percent: 0 })
    try {
      const result = await taskApi.upload(file, (percent) => {
        const entry = uploads.value.find((u) => u.id === id)
        if (entry) entry.percent = percent
      })
      insertImage(result.url)
    } catch {
      toastStore.error('图片上传失败')
    } finally {
      window.setTimeout(() => {
        uploads.value = uploads.value.filter((u) => u.id !== id)
      }, 400)
    }
  }
}

function insertImage(url: string) {
  const ta = textareaRef.value
  const snippet = `![](${url})`
  if (ta && document.activeElement === ta) {
    insertAtCaret(`${snippet}\n`)
  } else {
    update(`${source.value}${source.value.endsWith('\n') || !source.value ? '' : '\n'}${snippet}\n`)
  }
}

function pickImage() {
  const input = document.createElement('input')
  input.type = 'file'
  input.accept = 'image/*'
  input.onchange = () => {
    if (input.files) void handleFiles([...input.files])
  }
  input.click()
}

function onPaste(e: ClipboardEvent) {
  const files = e.clipboardData?.files
  if (files && files.length) {
    e.preventDefault()
    void handleFiles([...files])
  }
}
function onDrop(e: DragEvent) {
  if (e.dataTransfer?.files?.length) {
    e.preventDefault()
    void handleFiles([...e.dataTransfer.files])
  }
}

/* ---------- preview todos ---------- */
const rendered = computed(() => renderMarkdown(source.value))

function onPreviewClick(e: MouseEvent) {
  const target = e.target as HTMLElement
  if (target.tagName !== 'INPUT') return
  const input = target as HTMLInputElement
  if (input.type !== 'checkbox') return
  const host = e.currentTarget as HTMLElement
  const boxes = [...host.querySelectorAll('input[type=checkbox]')]
  const index = boxes.indexOf(input)
  toggleTodoAt(index)
}

const modeMeta = computed(() => {
  if (mode.value === 'edit') return { icon: Eye, title: '预览', active: false }
  if (mode.value === 'split') return { icon: Eye, title: '实时预览', active: true }
  return { icon: PencilLine, title: '返回编辑', active: false }
})

function cycleMode() {
  mode.value = mode.value === 'preview' ? 'split' : mode.value === 'split' ? 'edit' : 'preview'
}

function toggleTodoAt(index: number) {
  let seen = -1
  const lines = source.value.split('\n')
  for (let i = 0; i < lines.length; i++) {
    if (/^\s*- \[[ x]\]/.test(lines[i])) {
      seen++
      if (seen === index) {
        lines[i] = lines[i].replace(/\[([ x])\]/, (_, c: string) => (c === ' ' ? '[x]' : '[ ]'))
        update(lines.join('\n'))
        emitChange()
        return
      }
    }
  }
}

function focusEditor() {
  textareaRef.value?.focus()
}
defineExpose({ focusEditor })
</script>

<template>
  <div class="flex flex-col">
    <!-- toolbar：预览态下也常驻，无边框幽灵工具条 -->
    <div class="mb-4 flex w-fit items-center gap-0.5">
      <button class="toolbar-btn" title="粗体 ⌘B" @click="wrapSelection('**', '**')"><Bold :size="15" /></button>
      <button class="toolbar-btn" title="斜体 ⌘I" @click="wrapSelection('*', '*')"><Italic :size="15" /></button>
      <button class="toolbar-btn" title="标题" @click="prefixLines('## ')"><Heading :size="15" /></button>
      <button class="toolbar-btn" title="待办" @click="prefixLines('- [ ] ')"><ListChecks :size="15" /></button>
      <button class="toolbar-btn" title="列表" @click="prefixLines('- ')"><List :size="15" /></button>
      <button class="toolbar-btn" title="代码块" @click="prefixLines('```\n')"><Code :size="15" /></button>
      <button class="toolbar-btn" title="引用" @click="prefixLines('> ')"><Quote :size="15" /></button>
      <button class="toolbar-btn" title="图片" @click="pickImage"><ImageIcon :size="15" /></button>
      <span class="mx-1 h-4 w-px bg-[var(--border)]" />
      <button
        class="toolbar-btn"
        :class="modeMeta.active || mode === 'preview' ? 'bg-[var(--bg-selected)] text-[var(--text-strong)]' : ''"
        :title="modeMeta.title"
        @click="cycleMode"
      >
        <component :is="modeMeta.icon" :size="15" />
      </button>
    </div>

    <!-- upload progress lines -->
    <div v-for="u in uploads" :key="u.id" class="mb-1.5 h-[3px] w-[220px] overflow-hidden rounded-full bg-[var(--bg-subtle)]">
      <div
        class="h-full rounded-full bg-[var(--text-strong)] transition-[width] duration-150"
        :style="{ width: `${Math.max(6, u.percent)}%` }"
      />
    </div>

    <!-- edit only -->
    <div v-if="mode === 'edit'" class="relative">
      <textarea
        ref="textareaRef"
        :value="source"
        rows="18"
        class="w-full resize-y rounded-[8px] border border-[var(--control-border)] bg-[var(--bg-surface)] p-4 font-mono text-[13px] leading-[1.7] transition-all placeholder:text-[var(--text-faint)] hover:border-[var(--border-strong)] focus:border-[var(--text-strong)] focus:shadow-[0_0_0_3px_var(--accent-soft)]"
        placeholder="输入 / 唤起插入菜单…"
        @input="update(($event.target as HTMLTextAreaElement).value); detectSlash()"
        @keydown="onSlashKeydown"
        @paste="onPaste"
        @drop="onDrop"
      />
      <div
        v-if="slashOpen"
        class="absolute left-3 top-[52px] z-50 w-[216px] overflow-hidden rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)] py-1 shadow-[var(--shadow-pop)] anim-pop"
      >
        <p class="px-3 pb-1 pt-1.5 text-[11px] text-[var(--text-faint)]">插入</p>
        <button
          v-for="(item, i) in slashItems"
          :key="item.key"
          class="flex w-full items-center gap-2.5 px-2.5 h-8 text-[13px]"
          :class="i === slashIndex ? 'bg-[var(--bg-selected)] text-[var(--text-strong)]' : 'hover:bg-[var(--bg-hover)]'"
          @click="applySlash(item)"
          @mousemove="slashIndex = i"
        >
          <component :is="item.icon" :size="15" />
          {{ item.label }}
        </button>
      </div>
    </div>

    <!-- stacked: editor on top, live preview below -->
    <div v-if="mode === 'split'" class="flex flex-col gap-4">
      <div class="relative">
        <textarea
          ref="textareaRef"
          :value="source"
          rows="14"
          class="w-full resize-y rounded-[8px] border border-[var(--control-border)] bg-[var(--bg-surface)] p-4 font-mono text-[13px] leading-[1.7] transition-all placeholder:text-[var(--text-faint)] hover:border-[var(--border-strong)] focus:border-[var(--text-strong)] focus:shadow-[0_0_0_3px_var(--accent-soft)]"
          placeholder="输入 / 唤起插入菜单…"
          @input="update(($event.target as HTMLTextAreaElement).value); detectSlash()"
          @keydown="onSlashKeydown"
          @paste="onPaste"
          @drop="onDrop"
        />
        <div
          v-if="slashOpen"
          class="absolute left-3 top-[52px] z-50 w-[216px] overflow-hidden rounded-[12px] border border-[var(--border)] bg-[var(--bg-surface)] py-1 shadow-[var(--shadow-pop)] anim-pop"
        >
          <p class="px-3 pb-1 pt-1.5 text-[11px] uppercase tracking-wider text-[var(--text-faint)]">插入</p>
          <button
            v-for="(item, i) in slashItems"
            :key="item.key"
            class="flex w-full items-center gap-2.5 px-2.5 h-8 text-[13px]"
            :class="i === slashIndex ? 'bg-[var(--accent-soft)] text-[var(--accent)]' : 'hover:bg-[var(--bg-hover)]'"
            @click="applySlash(item)"
            @mousemove="slashIndex = i"
          >
            <component :is="item.icon" :size="15" />
            {{ item.label }}
          </button>
        </div>
      </div>
      <div class="rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)] p-4">
        <p v-if="!source" class="text-[12px] text-[var(--text-faint)]">开始输入，这里会实时显示渲染效果。</p>
        <div class="md-body" @click="onPreviewClick" v-html="rendered" />
      </div>
    </div>

    <!-- full preview -->
    <div
      v-if="mode === 'preview'"
      ref="previewRef"
      class="md-body"
      @click="onPreviewClick"
      v-html="rendered"
    />
  </div>
</template>

<style scoped>
.toolbar-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 28px;
  width: 28px;
  border-radius: 6px;
  color: var(--text-muted);
  transition: all 120ms var(--ease-micro);
}
.toolbar-btn:hover {
  background: var(--bg-hover);
  color: var(--text);
}
.toolbar-btn:active {
  transform: scale(0.94);
}
</style>
