<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useFieldStore } from '@/entities/field/store'
import { useTaskStore } from '@/entities/task/store'
import { useViewStore } from '@/entities/view/store'
import { useProjectStore } from '@/entities/project/store'
import { normalizeConfig } from '@/shared/lib/view-config'
import ViewToolbar from '@/features/view-toolbar/ViewToolbar.vue'
import TableView from '@/features/table-view/TableView.vue'
import BoardView from '@/features/board-view/BoardView.vue'
import CalendarView from '@/features/calendar-view/CalendarView.vue'
import Skeleton from '@/shared/ui/Skeleton.vue'
import EmptyState from '@/shared/ui/EmptyState.vue'
import type { Field } from '@/entities/field/types'
import type { Task } from '@/entities/task/types'
import type { View } from '@/entities/view/types'

const route = useRoute()
const router = useRouter()
const fieldStore = useFieldStore()
const taskStore = useTaskStore()
const viewStore = useViewStore()
const projectStore = useProjectStore()

const loading = ref(true)
const loadError = ref(false)
const firstLoadDone = ref(false)

const projectId = computed(() => String(route.params.projectId))
const viewIdParam = computed(() =>
  typeof route.params.viewId === 'string' ? route.params.viewId : null,
)

const fields = computed<Field[]>(() =>
  fieldStore.fields(projectId.value).slice().sort((a, b) => a.sort - b.sort),
)
const tasks = computed<Task[]>(() => taskStore.tasks(projectId.value))

const activeView = computed<View | null>(() => {
  const list = viewStore.views(projectId.value)
  if (viewIdParam.value) return list.find((v) => v.id === viewIdParam.value) ?? null
  return list[0] ?? null
})

async function loadProject() {
  loading.value = !firstLoadDone.value
  loadError.value = false
  try {
    await projectStore.load(true)
    const [fieldList, viewList, taskList] = await Promise.all([
      fieldStore.loadFor(projectId.value),
      viewStore.loadFor(projectId.value),
      taskStore.loadFor(projectId.value, viewIdParam.value ?? undefined),
    ])
    void fieldList
    void viewList
    void taskList
    firstLoadDone.value = true
    ensureViewInUrl(viewList)
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

function ensureViewInUrl(viewList: View[]) {
  if (viewIdParam.value) {
    if (!viewList.some((v) => v.id === viewIdParam.value) && viewList[0]) {
      router.replace(`/p/${projectId.value}/v/${viewList[0].id}`)
    }
    return
  }
  if (viewList[0] && route.name === 'project') {
    router.replace(`/p/${projectId.value}/v/${viewList[0].id}`)
  }
}

watch(projectId, () => {
  loadProject()
}, { immediate: true })

function onStewardChanged(): void {
  void loadProject()
}

onMounted(() => {
  window.addEventListener('workbench:steward-changed', onStewardChanged)
})

onBeforeUnmount(() => {
  window.removeEventListener('workbench:steward-changed', onStewardChanged)
})

watch(viewIdParam, async (next, previous) => {
  if (next !== previous && next) {
    try {
      await taskStore.loadFor(projectId.value, next)
    } catch {
      loadError.value = true
    }
  }
})

watch(
  () => [viewIdParam.value, tasks.value.length],
  () => {
    if (activeView.value && viewIdParam.value !== activeView.value.id) {
      // url correction handled elsewhere
    }
  },
)

function fieldResolver(id: string): Field | undefined {
  return fields.value.find((f) => f.id === id)
}

const normalizedConfig = computed(() =>
  activeView.value ? normalizeConfig(activeView.value.config) : null,
)
</script>

<template>
  <div class="flex h-full min-w-0 flex-col bg-surface md:mx-5 md:my-5 md:h-[calc(100%-40px)] md:rounded-2xl md:border md:border-line md:shadow-[var(--shadow-soft)]">
    <template v-if="loading">
      <div class="flex items-center gap-2 border-b border-[var(--border)] px-3 py-2">
        <Skeleton width="120px" height="26px" />
        <Skeleton width="90px" height="26px" />
      </div>
      <div class="flex-1 p-4 space-y-2">
        <Skeleton v-for="i in 9" :key="i" :height="i % 3 === 0 ? '32px' : '40px'" />
      </div>
    </template>

    <template v-else-if="loadError">
      <EmptyState
        title="加载失败"
        hint="无法连接服务器获取项目数据，请确认后端服务已启动。"
        cta="重新加载"
        @action="loadProject"
      />
    </template>

    <template v-else-if="!activeView">
      <EmptyState title="视图不存在" hint="该视图可能已被删除。" cta="回到项目" @action="router.replace('/p/' + projectId)" />
    </template>

    <template v-else>
      <ViewToolbar
        :project-id="projectId"
        :fields="fields"
        :view="activeView"
      />
      <div class="min-h-0 flex-1 overflow-hidden md:rounded-b-2xl">
        <TableView
          v-if="activeView.type === 'table'"
          :key="activeView.id"
          :project-id="projectId"
          :fields="fields"
          :tasks="tasks"
          :view="activeView"
          :config="normalizedConfig!"
          :field-resolver="fieldResolver"
        />
        <CalendarView
          v-else-if="activeView.type === 'calendar'"
          :key="activeView.id"
          :project-id="projectId"
          :fields="fields"
          :tasks="tasks"
          :view="activeView"
          :config="normalizedConfig!"
        />
        <BoardView
          v-else
          :key="activeView.id"
          :project-id="projectId"
          :fields="fields"
          :tasks="tasks"
          :view="activeView"
          :config="normalizedConfig!"
        />
      </div>
    </template>

    <RouterView />
  </div>
</template>
