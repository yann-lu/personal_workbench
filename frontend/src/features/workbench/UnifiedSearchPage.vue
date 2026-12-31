<script setup lang="ts">
import { Search, Cloud, HardDrive, FileText } from 'lucide-vue-next'
import Skeleton from '@/shared/ui/Skeleton.vue'
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { workbenchApi, type CloudHit } from '@/entities/workbench/api'
import { getDesktopBridge, type LocalHit, type LocalResource } from '@/shared/lib/desktop'

const router = useRouter()
const route = useRoute()
const bridge = getDesktopBridge()
const query = ref('')
const filter = ref('all')
const includeCloud = ref(!bridge)
const includeLocal = ref(Boolean(bridge))
const cloud = ref<CloudHit[]>([])
const local = ref<LocalHit[]>([])
const localResources = ref<LocalResource[]>([])
const cloudStatus = ref('')
const localStatus = ref(bridge ? '尚未搜索本地索引' : '本地资料仅在桌面端可检索')
const busy = ref(false)
const searched = ref(false)
const sources = { project: '项目', task: '任务', requirement: '需求', issue: '问题', resource: '资源' }

const shownCloud = computed(() =>
  cloud.value.filter((hit) => filter.value === 'all' || hit.source === filter.value),
)
const shownLocal = computed(() => local.value.filter((hit) => filter.value === 'all' || hit.kind === filter.value))

async function search() {
  const term = query.value.trim()
  if (!term || busy.value) return
  busy.value = true
  searched.value = true
  cloud.value = []
  local.value = []
  localResources.value = []
  const jobs: Promise<void>[] = []
  if (includeCloud.value) {
    cloudStatus.value = '搜索云端中'
    jobs.push(
      workbenchApi
        .search(term)
        .then((hits) => {
          cloud.value = hits
          cloudStatus.value = hits.length ? '' : '云端无匹配结果'
        })
        .catch(() => {
          cloudStatus.value = '云端搜索不可用或当前离线'
        }),
    )
  } else cloudStatus.value = '云端搜索未启用；勾选后才会发送关键词'
  if (includeLocal.value && bridge) {
    localStatus.value = '搜索本地中'
    jobs.push(
      Promise.all([bridge.localSearch(term), bridge.localResources()])
        .then(([hits, resources]) => {
          local.value = hits
          localResources.value = resources.filter((item) =>
            `${item.name} ${item.description} ${item.tags}`.toLowerCase().includes(term.toLowerCase()),
          )
          localStatus.value = hits.length || localResources.value.length ? '' : '本机授权资料中无匹配结果'
        })
        .catch(() => {
          localStatus.value = '本地桥接不可用，请检查可信来源与目录授权'
        }),
    )
  } else localStatus.value = bridge ? '本地搜索未启用' : '本地资料仅在桌面端可检索'
  await Promise.all(jobs)
  busy.value = false
}

function openCloud(hit: CloudHit) {
  if (hit.source === 'project') void router.push(`/p/${hit.id}`)
  else if (hit.source === 'task' && hit.projectId) void router.push(`/p/${hit.projectId}/task/${hit.id}`)
  else if (hit.source === 'requirement') void router.push(`/requirements/${hit.id}`)
  else if (hit.source === 'issue') void router.push(`/issues/${hit.id}`)
  else if (hit.source === 'resource') void router.push('/resources')
}

async function openLocal(id: string) {
  if (!bridge) return
  void router.push({
    path: '/local-library',
    query: { note: id, from: query.value.trim() ? `/search?q=${encodeURIComponent(query.value.trim())}` : '/search' },
  })
}

async function openResource(id: string) {
  try {
    await bridge?.localOpenResource(id)
  } catch {
    localStatus.value = '本地资源已移动或无法打开'
  }
}

onMounted(() => {
  const initial = typeof route.query.q === 'string' ? route.query.q : ''
  if (!initial.trim()) return
  query.value = initial
  filter.value = 'all'
  void search()
})
</script>

<template>
  <div class="h-full overflow-y-auto">
    <div class="page records space-y-5">
      <header>
        <h1 class="text-2xl font-bold">统一搜索</h1>
        <p class="text-sm text-[var(--text-muted)]">云端与本机各自检索，结果在此页面合并。</p>
      </header>
      <section class="panel space-y-4">
        <form class="flex gap-2" @submit.prevent="search">
          <input
            v-model="query"
            autofocus
            maxlength="100"
            required
            placeholder="输入项目、任务、问题或资源关键词"
            aria-label="搜索关键词"
            class="flex-1"
          />
          <button
            class="rounded bg-accent px-5 text-accent-contrast"
            :disabled="busy || !query.trim() || !(includeCloud || includeLocal)"
            type="submit"
          >
            <Search :size="16" />{{ busy ? '搜索中…' : '搜索' }}
          </button>
        </form>
        <div class="flex flex-wrap gap-4 text-[13px] text-muted">
          <label><input v-model="includeCloud" type="checkbox" /> 搜索云端（发送关键词）</label>
          <label v-if="bridge"><input v-model="includeLocal" type="checkbox" /> 搜索本机授权目录</label>
          <span v-if="!includeCloud && !includeLocal" class="text-warning">请选择搜索范围</span>
        </div>
      </section>
      <div class="flex flex-wrap gap-2">
        <button
          v-for="choice in [
            ['all', '全部'],
            ['task', '任务'],
            ['requirement', '需求'],
            ['issue', '问题'],
            ['project', '项目'],
            ['resource', '资源'],
            ['work', '工作笔记'],
            ['study', '学习笔记'],
          ]"
          :key="choice[0]"
          class="rounded-lg px-4 py-2 text-[13px] font-medium transition-colors"
          :aria-pressed="filter === choice[0]"
          :class="filter === choice[0] ? 'bg-accent-soft text-accent' : 'text-muted hover:bg-hover'"
          @click="filter = choice[0]!"
        >
          {{ choice[1] }}
        </button>
      </div>
      <Skeleton v-if="busy" height="100px" />
      <section v-if="filter === 'all' || !['work', 'study'].includes(filter)" class="panel space-y-3">
        <h2 class="section-title"><Cloud :size="18" />云端工作台</h2>
        <p v-if="!searched" class="text-[13px] text-muted">输入关键词后按回车搜索。</p>
        <p v-else-if="!shownCloud.length && !cloudStatus" class="text-[13px] text-muted">此分类暂无匹配结果</p>
        <p v-if="cloudStatus" class="text-sm text-[var(--text-muted)]">{{ cloudStatus }}</p>
        <button
          v-for="hit in shownCloud"
          :key="hit.source + hit.id"
          class="block w-full rounded-lg border-t border-line px-3 py-4 text-left hover:bg-hover"
          @click="openCloud(hit)"
        >
          <strong>{{ hit.title }}</strong
          ><span class="ml-2 text-xs">{{ sources[hit.source] }} {{ hit.context ? ' · ' + hit.context : '' }}</span>
          <p v-if="hit.excerpt" class="text-sm text-[var(--text-muted)]">{{ hit.excerpt }}</p>
          <small>{{ hit.updatedAt }}</small>
        </button>
      </section>
      <section v-if="filter === 'all' || ['work', 'study'].includes(filter)" class="panel space-y-3">
        <h2 class="section-title"><FileText :size="18" />本机 Markdown</h2>
        <p v-if="!shownLocal.length && !localStatus" class="text-[13px] text-muted">此分类暂无匹配结果</p>
        <p v-if="localStatus" class="text-sm text-[var(--text-muted)]">{{ localStatus }}</p>
        <button
          v-for="hit in shownLocal"
          :key="hit.id"
          class="block w-full rounded-lg border-t border-line px-3 py-4 text-left hover:bg-hover"
          @click="openLocal(hit.id)"
        >
          <strong>{{ hit.title }}</strong
          ><span class="ml-2 text-xs"
            >{{ hit.kind === 'work' ? '工作' : '学习' }} · {{ hit.root }}/{{ hit.relativePath }}</span
          >
          <p v-if="hit.excerpt" class="text-sm text-[var(--text-muted)]">{{ hit.excerpt }}</p>
          <small>{{ hit.updatedAt }}</small>
        </button>
      </section>
      <section v-if="filter === 'all' || filter === 'resource'" class="panel space-y-3">
        <h2 class="section-title"><HardDrive :size="18" />本机资源</h2>
        <p v-if="!localResources.length" class="text-[13px] text-muted">
          {{ bridge ? localStatus || '暂无匹配资源' : '本机文件和目录仅在桌面端可用。' }}
        </p>
        <button
          v-for="item in localResources"
          :key="item.id"
          class="block w-full rounded-lg border-t border-line px-3 py-4 text-left hover:bg-hover"
          @click="openResource(item.id)"
        >
          <strong>{{ item.name }}</strong
          ><span class="ml-2 text-xs">{{ item.category }} · {{ item.fileName }}</span>
          <p class="text-sm">{{ item.description }}</p>
        </button>
      </section>
    </div>
  </div>
</template>
