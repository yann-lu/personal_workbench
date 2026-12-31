<script setup lang="ts">
import EmptyState from '@/shared/ui/EmptyState.vue'
import Skeleton from '@/shared/ui/Skeleton.vue'
import { onMounted, ref } from 'vue'
import { workbenchApi, type ResourceInput, type ResourceLink } from '@/entities/workbench/api'
import { useProjectStore } from '@/entities/project/store'
import { getDesktopBridge, type LocalResource } from '@/shared/lib/desktop'
import { isHttpLink, isSensitiveResource, maskResourceValue } from '@/shared/lib/resource-value'
import { useToastStore } from '@/shared/ui/toast-store'

const loading = ref(true)
const loadFailed = ref(false)
const projects = useProjectStore()
const bridge = getDesktopBridge()
const toastStore = useToastStore()
const localRows = ref<LocalResource[]>([])
const localDraft = ref({ name: '', description: '', category: '', tags: '', projectId: null as number | null })
const rows = ref<ResourceLink[]>([])
const error = ref('')
const saving = ref(false)
const editor = ref<HTMLElement>()
const editing = ref<number | null>(null)
const revealed = ref<Record<number, boolean>>({})
const copiedId = ref<number | null>(null)
let copiedTimer: number | undefined
const empty = (): ResourceInput => ({
  name: '',
  url: '',
  description: '',
  category: '',
  tags: '',
  projectId: null,
})
const draft = ref<ResourceInput>(empty())

async function load() {
  loading.value = true
  loadFailed.value = false
  error.value = ''
  try {
    rows.value = await workbenchApi.resources()
    if (bridge) localRows.value = await bridge.localResources()
  } catch {
    loadFailed.value = true
  } finally {
    loading.value = false
  }
}

function resetEditor() {
  editing.value = null
  draft.value = empty()
  error.value = ''
}

async function save() {
  if (saving.value) return
  const name = draft.value.name.trim()
  const url = draft.value.url.trim()
  if (!name || !url) {
    error.value = '请填写名称与资源值'
    return
  }
  saving.value = true
  error.value = ''
  try {
    const payload: ResourceInput = { ...draft.value, name, url }
    if (editing.value) await workbenchApi.updateResource(editing.value, payload)
    else await workbenchApi.createResource(payload)
    resetEditor()
    await load()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '保存失败'
  } finally {
    saving.value = false
  }
}

function edit(item: ResourceLink) {
  error.value = ''
  editor.value?.scrollIntoView({ block: 'start' })
  editing.value = item.id
  draft.value = {
    name: item.name,
    url: item.url,
    description: item.description ?? '',
    category: item.category ?? '',
    tags: item.tags ?? '',
    projectId: item.projectId,
  }
}

async function remove(id: number) {
  if (!window.confirm('删除此资源？')) return
  try {
    await workbenchApi.deleteResource(id)
    if (editing.value === id) resetEditor()
    await load()
  } catch {
    error.value = '删除失败'
  }
}

function isLink(item: ResourceLink) {
  return isHttpLink(item.url)
}

function linkHref(item: ResourceLink) {
  return item.url.trim()
}

function isHidden(item: ResourceLink) {
  return isSensitiveResource(item) && !revealed.value[item.id]
}

function displayValue(item: ResourceLink) {
  return isHidden(item) ? maskResourceValue(item.url) : item.url
}

function toggleReveal(item: ResourceLink) {
  revealed.value = { ...revealed.value, [item.id]: !revealed.value[item.id] }
}

function fallbackCopy(text: string) {
  const area = document.createElement('textarea')
  area.value = text
  area.setAttribute('readonly', '')
  area.style.position = 'fixed'
  area.style.opacity = '0'
  document.body.appendChild(area)
  area.select()
  const ok = document.execCommand('copy')
  document.body.removeChild(area)
  if (!ok) throw new Error('copy failed')
}

async function copyValue(item: ResourceLink) {
  try {
    try {
      if (!navigator.clipboard?.writeText) throw new Error('clipboard unavailable')
      await navigator.clipboard.writeText(item.url)
    } catch {
      fallbackCopy(item.url)
    }
    copiedId.value = item.id
    toastStore.success('已复制资源值')
    if (copiedTimer) window.clearTimeout(copiedTimer)
    copiedTimer = window.setTimeout(() => {
      if (copiedId.value === item.id) copiedId.value = null
    }, 1800)
  } catch {
    toastStore.error('复制失败，请手动选择文本复制')
  }
}

async function addLocal() {
  if (!bridge) return
  try {
    await bridge.localAddResource(localDraft.value)
    await load()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '选择本地资源失败'
  }
}

async function removeLocal(id: string) {
  if (!bridge || !window.confirm('移除本机资源入口？')) return
  try {
    await bridge.localRemoveResource(id)
    await load()
  } catch {
    error.value = '移除失败'
  }
}

async function openLocal(id: string) {
  try {
    await bridge?.localOpenResource(id)
  } catch {
    error.value = '本机路径已变化或无法打开'
  }
}

onMounted(load)
</script>

<template>
  <div class="h-full overflow-y-auto">
    <div class="page records space-y-5">
      <header>
        <h1 class="text-2xl font-bold">资源</h1>
        <p class="text-sm text-[var(--text-muted)]">
          云端保存资源内容及描述，不同步外部链接目标内容或本地路径。
        </p>
      </header>
      <p v-if="error" role="alert" class="text-[var(--danger)]">{{ error }}</p>
      <section ref="editor" class="panel scroll-mt-24">
        <h2 class="mb-3 font-semibold">{{ editing ? '编辑资源' : '添加资源' }}</h2>
        <div class="editor-grid">
          <label
            >名称 *
            <input
              v-model="draft.name"
              placeholder="名称"
              aria-label="名称"
              class="rounded border p-2 bg-[var(--bg-surface)]"
            />
          </label>
          <label
            >资源值 *
            <input
              v-model="draft.url"
              placeholder="https://... 或令牌、命令、文本等"
              aria-label="资源值"
              autocomplete="off"
              spellcheck="false"
              maxlength="2048"
              class="rounded border p-2 bg-[var(--bg-surface)]"
            />
          </label>
          <label
            >描述
            <input
              v-model="draft.description"
              placeholder="描述"
              aria-label="描述"
              class="rounded border p-2 bg-[var(--bg-surface)]"
            />
          </label>
          <label
            >分类
            <input
              v-model="draft.category"
              placeholder="分类"
              aria-label="分类"
              class="rounded border p-2 bg-[var(--bg-surface)]"
            />
          </label>
          <label
            >标签
            <input
              v-model="draft.tags"
              placeholder="标签，逗号分隔"
              aria-label="标签"
              class="rounded border p-2 bg-[var(--bg-surface)]"
            />
          </label>
          <label
            >关联项目
            <select
              v-model.number="draft.projectId"
              aria-label="关联项目"
              class="rounded border p-2 bg-[var(--bg-surface)]"
            >
              <option :value="null">不关联项目</option>
              <option v-for="p in projects.active" :key="p.id" :value="Number(p.id)">{{ p.name }}</option>
            </select>
          </label>
        </div>
        <div class="mt-3 flex flex-wrap gap-2">
          <button
            class="rounded bg-[var(--accent)] px-4 py-2 text-[var(--accent-contrast)]"
            :disabled="saving || !draft.name.trim() || !draft.url.trim()"
            @click="save"
          >
            {{ saving ? '保存中…' : '保存' }}</button
          ><button
            v-if="editing"
            class="rounded border px-4"
            @click="resetEditor"
          >
            取消</button
          ><span v-if="!draft.name.trim() || !draft.url.trim()" class="self-center text-xs text-muted"
            >请填写名称与资源值</span
          >
        </div>
      </section>
      <section class="space-y-3">
        <h2 class="font-semibold">已保存资源 · {{ rows.length }}</h2>
        <Skeleton v-if="loading" height="88px" />
        <p v-else-if="loadFailed" role="alert">资源加载失败<button @click="load">重试</button></p>
        <EmptyState
          v-else-if="!rows.length"
          title="暂无资源"
          hint="保存常用链接、令牌、命令或文本后，可在这里查看、复制或打开。"
        />
        <article v-for="item in rows" :key="item.id" class="panel space-y-2">
          <div class="flex flex-wrap items-center gap-2">
            <a
              v-if="isLink(item)"
              class="break-all font-semibold text-[var(--accent)]"
              :href="linkHref(item)"
              target="_blank"
              rel="noopener noreferrer"
              >{{ item.name }}</a
            >
            <span v-else class="break-all font-semibold">{{ item.name }}</span>
            <span class="rounded-full border border-[var(--border)] px-2 py-0.5 text-[11px] text-[var(--text-muted)]">
              {{ isLink(item) ? '链接' : '文本' }}
            </span>
          </div>
          <p v-if="item.description" class="text-sm">{{ item.description }}</p>
          <div class="flex items-start gap-2 rounded-lg bg-[var(--bg-subtle)] px-3 py-2">
            <a
              v-if="isLink(item)"
              :href="linkHref(item)"
              target="_blank"
              rel="noopener noreferrer"
              class="min-w-0 flex-1 break-all text-xs text-[var(--accent)]"
              >{{ item.url }}</a
            >
            <code
              v-else
              class="min-w-0 flex-1 whitespace-pre-wrap break-all font-mono text-xs text-[var(--text-strong)]"
              >{{ displayValue(item) }}</code
            >
            <button
              v-if="!isLink(item) && isSensitiveResource(item)"
              type="button"
              class="shrink-0 text-xs text-[var(--accent)]"
              :aria-label="(revealed[item.id] ? '隐藏 ' : '显示 ') + item.name"
              @click="toggleReveal(item)"
            >
              {{ revealed[item.id] ? '隐藏' : '显示' }}
            </button>
            <button
              type="button"
              class="shrink-0 text-xs text-[var(--accent)]"
              :aria-label="'复制 ' + item.name"
              @click="copyValue(item)"
            >
              {{ copiedId === item.id ? '已复制' : '复制' }}
            </button>
          </div>
          <p v-if="item.category || item.tags" class="text-xs text-[var(--text-muted)]">
            {{ [item.category, item.tags].filter(Boolean).join(' · ') }}
          </p>
          <div class="mt-2 flex gap-3 text-sm">
            <button @click="edit(item)">编辑</button
            ><button class="text-[var(--danger)]" @click="remove(item.id)">删除</button>
          </div>
        </article>
      </section>
      <section v-if="bridge" class="space-y-3">
        <h2 class="font-semibold">本机文件与目录入口</h2>
        <p class="text-sm text-[var(--text-muted)]">路径仅保存在这台 Mac，选择后才会授权该入口。</p>
        <div class="grid gap-2 md:grid-cols-2">
          <input
            v-model="localDraft.name"
            placeholder="名称（默认文件名）"
            class="rounded border p-2 bg-[var(--bg-surface)]"
          /><input
            v-model="localDraft.description"
            placeholder="描述"
            class="rounded border p-2 bg-[var(--bg-surface)]"
          /><input
            v-model="localDraft.category"
            placeholder="分类"
            class="rounded border p-2 bg-[var(--bg-surface)]"
          /><input
            v-model="localDraft.tags"
            placeholder="标签"
            class="rounded border p-2 bg-[var(--bg-surface)]"
          /><select
            v-model.number="localDraft.projectId"
            aria-label="本地资源关联项目"
            class="rounded border p-2 bg-[var(--bg-surface)]"
          >
            <option :value="null">不关联项目</option>
            <option v-for="p in projects.active" :key="p.id" :value="Number(p.id)">{{ p.name }}</option>
          </select>
        </div>
        <button class="rounded border px-4 py-2" @click="addLocal">选择本机文件或目录</button>
        <article v-for="item in localRows" :key="item.id" class="rounded-xl border border-[var(--border)] p-3">
          <button class="font-semibold text-[var(--accent)]" @click="openLocal(item.id)">{{ item.name }}</button
          ><span class="ml-2 text-xs text-[var(--text-muted)]">{{ item.fileName }}</span>
          <p class="text-sm">{{ item.description }}</p>
          <button class="text-sm text-[var(--danger)]" @click="removeLocal(item.id)">移除</button>
        </article>
      </section>
    </div>
  </div>
</template>
