<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { workbenchApi, type CloudHit } from '@/entities/workbench/api'
import { getDesktopBridge, type LocalHit, type LocalResource } from '@/shared/lib/desktop'

const router = useRouter()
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

const shownCloud = computed(() => cloud.value.filter((hit) => filter.value === 'all' || hit.source === filter.value))
const shownLocal = computed(() => local.value.filter((hit) => filter.value === 'all' || hit.kind === filter.value))

async function search() {
  const term = query.value.trim()
  if (!term || busy.value) return
  busy.value = true
  cloud.value = []; local.value = []; localResources.value = []
  const jobs: Promise<void>[] = []
  if (includeCloud.value) {
    cloudStatus.value = '搜索云端中'
    jobs.push(workbenchApi.search(term).then((hits) => { cloud.value = hits; cloudStatus.value = hits.length ? '' : '云端无匹配结果' })
      .catch(() => { cloudStatus.value = '云端搜索不可用或当前离线' }))
  } else cloudStatus.value = '云端搜索未启用；勾选后才会发送关键词'
  if (includeLocal.value && bridge) {
    localStatus.value = '搜索本地中'
    jobs.push(Promise.all([bridge.localSearch(term), bridge.localResources()]).then(([hits, resources]) => {
      local.value = hits
      localResources.value = resources.filter((item) =>
        `${item.name} ${item.description} ${item.tags}`.toLowerCase().includes(term.toLowerCase()))
      localStatus.value = hits.length || localResources.value.length ? '' : '本机授权资料中无匹配结果'
    })
      .catch(() => { localStatus.value = '本地桥接不可用，请检查可信来源与目录授权' }))
  } else localStatus.value = bridge ? '本地搜索未启用' : '本地资料仅在桌面端可检索'
  await Promise.all(jobs)
  busy.value = false
}

function openCloud(hit: CloudHit) {
  if (hit.source === 'project') void router.push(`/p/${hit.id}`)
  else if (hit.source === 'task' && hit.projectId) void router.push(`/p/${hit.projectId}/task/${hit.id}`)
  else if (hit.source === 'issue') void router.push('/issues')
  else if (hit.source === 'resource') void router.push('/resources')
}

async function openLocal(id: string) {
  try { await bridge?.localOpen(id) }
  catch { localStatus.value = '文件已删除或授权已撤销' }
}

async function openResource(id: string) {
  try { await bridge?.localOpenResource(id) }
  catch { localStatus.value = '本地资源已移动或无法打开' }
}
</script>

<template>
  <main class="h-full overflow-y-auto p-6 text-[var(--text)]"><div class="mx-auto max-w-[900px] space-y-6">
    <header><h1 class="text-2xl font-bold">统一搜索</h1><p class="text-sm text-[var(--text-muted)]">云端与本机各自检索，结果在此页面合并。</p></header>
    <form class="flex gap-2" @submit.prevent="search"><input v-model="query" autofocus maxlength="100" placeholder="搜索关键词" aria-label="搜索关键词" class="min-w-0 flex-1 rounded border p-2 bg-[var(--bg-surface)]" /><button class="rounded bg-[var(--accent)] px-4 text-[var(--accent-contrast)]" :disabled="busy" type="submit">搜索</button></form>
    <div class="flex flex-wrap gap-4 text-sm"><label><input v-model="includeCloud" type="checkbox" /> 搜索云端（发送关键词）</label><label v-if="bridge"><input v-model="includeLocal" type="checkbox" /> 搜索本机授权目录</label></div>
    <div class="flex flex-wrap gap-2"><button v-for="choice in [['all','全部'],['work','工作笔记'],['study','学习笔记'],['task','任务'],['issue','问题'],['project','项目'],['resource','资源']]" :key="choice[0]" class="rounded-full border px-3 py-1 text-sm" :class="filter === choice[0] ? 'bg-[var(--bg-selected)] font-semibold' : ''" @click="filter = choice[0]!">{{ choice[1] }}</button></div>
    <section v-if="filter === 'all' || !['work','study'].includes(filter)" class="space-y-2"><h2 class="font-semibold">云端工作台</h2><p v-if="cloudStatus" class="text-sm text-[var(--text-muted)]">{{ cloudStatus }}</p><button v-for="hit in shownCloud" :key="hit.source + hit.id" class="block w-full rounded-xl border border-[var(--border)] p-3 text-left hover:bg-[var(--bg-hover)]" @click="openCloud(hit)"><strong>{{ hit.title }}</strong><span class="ml-2 text-xs">{{ hit.source }} · {{ hit.context }}</span><p v-if="hit.excerpt" class="text-sm text-[var(--text-muted)]">{{ hit.excerpt }}</p><small>{{ hit.updatedAt }}</small></button></section>
    <section v-if="filter === 'all' || ['work','study'].includes(filter)" class="space-y-2"><h2 class="font-semibold">本机 Markdown</h2><p v-if="localStatus" class="text-sm text-[var(--text-muted)]">{{ localStatus }}</p><button v-for="hit in shownLocal" :key="hit.id" class="block w-full rounded-xl border border-[var(--border)] p-3 text-left hover:bg-[var(--bg-hover)]" @click="openLocal(hit.id)"><strong>{{ hit.title }}</strong><span class="ml-2 text-xs">{{ hit.kind === 'work' ? '工作' : '学习' }} · {{ hit.root }}/{{ hit.relativePath }}</span><p v-if="hit.excerpt" class="text-sm text-[var(--text-muted)]">{{ hit.excerpt }}</p><small>{{ hit.updatedAt }}</small></button></section>
    <section v-if="filter === 'all' || filter === 'resource'" class="space-y-2"><h2 class="font-semibold">本机资源</h2><button v-for="item in localResources" :key="item.id" class="block w-full rounded-xl border border-[var(--border)] p-3 text-left" @click="openResource(item.id)"><strong>{{ item.name }}</strong><span class="ml-2 text-xs">{{ item.category }} · {{ item.fileName }}</span><p class="text-sm">{{ item.description }}</p></button></section>
  </div></main>
</template>
