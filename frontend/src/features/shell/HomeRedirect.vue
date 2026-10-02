<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useProjectStore } from '@/entities/project/store'
import { useUiStore } from '@/stores/ui'
import EmptyState from '@/shared/ui/EmptyState.vue'
import Button from '@/shared/ui/Button.vue'

const projectStore = useProjectStore()
const uiStore = useUiStore()
const router = useRouter()
const ready = ref(false)

onMounted(async () => {
  await projectStore.load(true)
  const recentId = uiStore.recent.find((id) => projectStore.getById(id) && !projectStore.getById(id)?.archived)
  const target = recentId ?? projectStore.active[0]?.id
  if (target) {
    router.replace(`/p/${target}`)
  } else {
    ready.value = true
  }
})

async function createFirst() {
  const project = await projectStore.create({ name: '我的第一个项目' })
  router.replace(`/p/${project.id}`)
}
</script>

<template>
  <div v-if="ready" class="h-full">
    <EmptyState
      title="从一个项目开始"
      hint="项目是任务的容器：在表格里录入任务，在看板上拖动状态，为每个任务写下深度记录。"
      cta="新建项目"
      @action="createFirst"
    />
  </div>
  <div v-else class="flex h-full items-center justify-center">
    <div class="h-5 w-5 rounded-full border-2 border-[var(--accent)] border-t-transparent animate-spin" />
  </div>
</template>
