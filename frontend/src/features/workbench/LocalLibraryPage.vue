<script setup lang="ts">
import { FolderLock, Search } from 'lucide-vue-next'
import Skeleton from '@/shared/ui/Skeleton.vue'
import { onMounted, ref } from 'vue'
import { getDesktopBridge, type LocalRoot, type LocalHit } from '@/shared/lib/desktop'

const bridge = getDesktopBridge()
const roots = ref<LocalRoot[]>([])
const recent = ref<LocalHit[]>([])
const kind = ref<'work' | 'study'>('work')
const excludes = ref('')
const error = ref('')
const loading = ref(false)
const busy = ref(false)

async function load() {
  if (!bridge) return
  loading.value = true
  error.value = ''
  try {
    roots.value = await bridge.localRoots()
    recent.value = await bridge.localRecent()
  } catch {
    error.value = '桌面本地索引不可用，请检查 HTTPS 可信来源配置'
  } finally {
    loading.value = false
  }
}

function rules(text: string): string[] {
  return text
    .split('\n')
    .map((item) => item.trim())
    .filter(Boolean)
}

async function add() {
  if (!bridge || busy.value) return
  busy.value = true
  error.value = ''
  try {
    await bridge.localAddRoot(kind.value, rules(excludes.value))
    await load()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '授权失败'
  } finally {
    busy.value = false
  }
}

async function update(root: LocalRoot, value: string) {
  if (!bridge) return
  try {
    await bridge.localSetExcludes(root.id, rules(value))
    await load()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '更新排除规则失败'
  }
}

async function revoke(id: string) {
  if (!bridge || !window.confirm('撤销目录授权并清理该目录索引？')) return
  try {
    await bridge.localRemoveRoot(id)
    await load()
  } catch {
    error.value = '撤销授权失败'
  }
}

async function open(id: string) {
  try {
    await bridge?.localOpen(id)
  } catch {
    error.value = '文件已删除或不在授权目录内'
  }
}

onMounted(load)
</script>

<template>
  <div class="h-full overflow-y-auto">
    <div class="page records space-y-5">
      <header>
        <h1 class="text-2xl font-bold">本地 Markdown</h1>
        <p class="text-sm text-[var(--text-muted)]">
          仅在此 Mac 上索引授权目录，原文件只读。索引、查询和正文不发送到云端 API。
        </p>
      </header>
      <p v-if="error" role="alert" class="text-[var(--danger)]">{{ error }}</p>
      <section v-if="!bridge" class="panel">
        <div class="mx-auto flex max-w-md flex-col items-center gap-4 py-10 text-center">
          <div class="grid size-16 place-items-center rounded-2xl bg-accent-soft text-accent">
            <FolderLock :size="30" />
          </div>
          <h2>请在桌面端打开本地笔记</h2>
          <p class="text-sm leading-6 text-muted">
            当前浏览器无法访问本机目录。使用 Mac 桌面端选择工作或学习目录后，即可在统一搜索中检索 Markdown。
          </p>
          <RouterLink to="/search" class="rounded border px-4 text-accent"
            ><Search :size="15" />前往统一搜索</RouterLink
          >
        </div>
      </section>
      <Skeleton v-else-if="loading" height="110px" />
      <template v-else>
        <section class="panel">
          <h2 class="font-semibold">新增目录授权</h2>
          <div class="mt-3 flex gap-2">
            <select v-model="kind" aria-label="目录类型" class="rounded border p-2 bg-[var(--bg-surface)]">
              <option value="work">工作</option>
              <option value="study">学习</option></select
            ><button
              class="rounded bg-[var(--accent)] px-4 text-[var(--accent-contrast)]"
              :disabled="busy"
              @click="add"
            >
              选择目录
            </button>
          </div>
          <textarea
            v-model="excludes"
            class="mt-3 w-full rounded border p-2 bg-[var(--bg-surface)]"
            rows="3"
            placeholder="可选排除规则：每行一个目录内相对路径，如 archive 或 private/note.md"
            aria-label="排除规则"
          />
          <p class="text-xs text-[var(--text-muted)]">
            默认零授权；隐藏目录和符号链接不会索引。每次搜索会增量检查新增、修改和删除的 Markdown。
          </p>
        </section>
        <section class="panel space-y-3">
          <h2 class="font-semibold">已授权目录</h2>
          <article v-for="root in roots" :key="root.id" class="panel">
            <div class="flex items-center gap-3">
              <strong>{{ root.name }}</strong
              ><span class="text-xs">{{ root.kind === 'work' ? '工作' : '学习' }}</span
              ><button class="ml-auto text-sm text-[var(--danger)]" @click="revoke(root.id)">撤销授权</button>
            </div>
            <label class="mt-2 block text-sm"
              >排除规则（相对路径，每行一项）<textarea
                :key="root.id + root.excludes.join(',')"
                :value="root.excludes.join('\n')"
                rows="2"
                class="mt-1 w-full rounded border p-2 bg-[var(--bg-surface)]"
                @change="update(root, ($event.target as HTMLTextAreaElement).value)"
              />
            </label>
          </article>
          <p v-if="roots.length === 0" class="text-sm text-[var(--text-muted)]">尚未授权任何目录。</p>
        </section>
        <section class="panel space-y-3">
          <h2 class="font-semibold">最近修改的笔记</h2>
          <p v-if="!recent.length" class="text-sm text-muted">暂无笔记</p>
          <button
            v-for="hit in recent"
            :key="hit.id"
            class="block w-full rounded border border-[var(--border)] p-3 text-left hover:bg-[var(--bg-hover)]"
            @click="open(hit.id)"
          >
            <strong>{{ hit.title }}</strong
            ><span class="ml-2 text-xs text-[var(--text-muted)]"
              >{{ hit.root }}/{{ hit.relativePath }} · {{ hit.updatedAt }}</span
            >
          </button>
        </section>
      </template>
    </div>
  </div>
</template>
