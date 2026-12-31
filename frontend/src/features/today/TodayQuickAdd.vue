<script setup lang="ts">
import { ref } from 'vue'
import { ChevronDown, Plus } from 'lucide-vue-next'
import { convertStandaloneTask, createStandaloneTask } from '@/entities/today/api'
import { useTodayStore } from '@/entities/today/store'
import type { StandaloneCategory } from '@/entities/today/types'
import { useProjectStore } from '@/entities/project/store'
import { useToastStore } from '@/shared/ui/toast-store'

const projectStore = useProjectStore()
const todayStore = useTodayStore()
const toastStore = useToastStore()

const draft = ref('')
const category = ref<StandaloneCategory>('')
const projectId = ref('')
const saving = ref(false)
const optionsOpen = ref(false)
const inputEl = ref<HTMLInputElement | null>(null)

const categoryOptions: Array<{ value: Exclude<StandaloneCategory, ''>; label: string }> = [
  { value: 'followup', label: '跟进' },
  { value: 'test', label: '测试' },
  { value: 'temp', label: '临时' },
]

function localDate(date: Date): string {
  const y = date.getFullYear()
  const m = String(date.getMonth() + 1).padStart(2, '0')
  const d = String(date.getDate()).padStart(2, '0')
  return `${y}-${m}-${d}`
}

function toggleOptions(): void {
  optionsOpen.value = !optionsOpen.value
  if (optionsOpen.value && !projectStore.loaded) {
    projectStore.load().catch(() => {})
  }
}

function selectCategory(value: Exclude<StandaloneCategory, ''>): void {
  category.value = category.value === value ? '' : value
}

async function submit(): Promise<void> {
  if (saving.value) return
  const title = draft.value.trim()
  if (!title) {
    toastStore.error('先写下一件要做的事')
    inputEl.value?.focus()
    return
  }
  saving.value = true
  const chosenProject = projectId.value
  try {
    const item = await createStandaloneTask({
      title,
      scheduledDate: localDate(new Date()),
      category: category.value || null,
    })
    if (chosenProject) {
      const projectName = projectStore.getById(chosenProject)?.name || '所选项目'
      try {
        await convertStandaloneTask(item.id, chosenProject)
        toastStore.success(`已加入项目「${projectName}」并列入今天`)
      } catch {
        toastStore.error('已保存为今天的独立任务，但关联项目失败；可在任务旁重新关联')
      }
    } else {
      toastStore.success('已加入今天')
    }
    draft.value = ''
    category.value = ''
    projectId.value = ''
    inputEl.value?.focus()
  } catch {
    toastStore.error('没加上，标题已保留，请稍后重试')
  } finally {
    saving.value = false
    try {
      await todayStore.refresh()
    } catch {
      // 保留当前页面状态，稍后可手动刷新
    }
  }
}
</script>

<template>
  <section class="quick-add" aria-label="快速添加今天任务">
    <form class="quick-form" @submit.prevent="submit">
      <input
        ref="inputEl"
        v-model="draft"
        type="text"
        maxlength="512"
        aria-label="快速添加今天任务"
        placeholder="今天要做什么？"
        autocomplete="off"
      />
      <button type="submit" class="quick-submit" :disabled="saving || !draft.trim()">
        <Plus :size="15" />{{ saving ? '添加中…' : projectId ? '加入项目' : '添加' }}
      </button>
    </form>
    <div class="quick-foot">
      <span>默认记为独立任务，不归属项目</span>
      <button
        type="button"
        class="options-toggle"
        :aria-expanded="optionsOpen"
        aria-controls="today-quick-options"
        @click="toggleOptions"
      >
        更多选项
        <ChevronDown :size="13" :class="{ rotate: optionsOpen }" />
      </button>
    </div>
    <div v-if="optionsOpen" id="today-quick-options" class="quick-options">
      <div class="category-group" aria-label="任务类型（可选）">
        <button
          v-for="option in categoryOptions"
          :key="option.value"
          type="button"
          class="category-chip"
          :class="{ active: category === option.value }"
          :aria-pressed="category === option.value"
          @click="selectCategory(option.value)"
        >
          {{ option.label }}
        </button>
      </div>
      <label class="project-pick">
        <span>归属项目（可选）</span>
        <select v-model="projectId" aria-label="归属项目（可选）">
          <option value="">不归属项目</option>
          <option v-for="project in projectStore.active" :key="project.id" :value="project.id">
            {{ project.name }}
          </option>
        </select>
      </label>
    </div>
  </section>
</template>

<style scoped>
.quick-add {
  margin-bottom: 14px;
  padding: 10px 12px 8px;
  border: 1px solid var(--border);
  border-radius: 14px;
  background: var(--bg-surface);
  box-shadow: var(--shadow-soft);
}
.quick-form {
  display: flex;
  align-items: center;
  gap: 8px;
}
.quick-form input {
  height: 44px;
  min-width: 0;
  flex: 1;
  padding: 0 4px;
  border: 0;
  background: transparent;
  color: var(--text-strong);
  font-size: 15px;
  outline: none;
}
.quick-form input::placeholder {
  color: var(--text-faint);
}
.quick-submit {
  display: inline-flex;
  height: 36px;
  flex: none;
  align-items: center;
  gap: 5px;
  padding: 0 13px;
  border-radius: 9px;
  background: var(--accent);
  color: var(--accent-contrast);
  font-size: 12.5px;
  font-weight: 650;
  white-space: nowrap;
}
.quick-submit:hover:not(:disabled) {
  background: var(--accent-hover);
}
.quick-submit:disabled {
  cursor: not-allowed;
  opacity: 0.45;
}
.quick-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 27px;
  padding: 3px 4px 0;
  color: var(--text-faint);
  font-size: 10.5px;
}
.options-toggle {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  color: var(--text-muted);
  font-size: 10.5px;
  font-weight: 600;
}
.options-toggle:hover {
  color: var(--accent);
}
.options-toggle svg {
  transition: transform 140ms ease;
}
.options-toggle svg.rotate {
  transform: rotate(180deg);
}
.quick-options {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: 9px;
  margin-top: 7px;
  padding: 10px 4px 3px;
  border-top: 1px solid var(--border);
}
.category-group {
  display: inline-flex;
  gap: 4px;
}
.category-chip {
  height: 30px;
  padding: 0 10px;
  border: 1px solid var(--border);
  border-radius: 999px;
  color: var(--text-muted);
  font-size: 11.5px;
}
.category-chip:hover {
  border-color: var(--border-strong);
  color: var(--text-strong);
}
.category-chip.active {
  border-color: var(--accent);
  background: var(--accent-soft);
  color: var(--accent);
  font-weight: 650;
}
.project-pick {
  display: grid;
  min-width: 170px;
  flex: 1;
  gap: 3px;
  color: var(--text-faint);
  font-size: 10.5px;
}
.project-pick select {
  height: 30px;
  padding: 0 8px;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: var(--bg-surface);
  color: var(--text);
  font-size: 11.5px;
}
@media (max-width: 520px) {
  .quick-add {
    padding: 8px 10px 7px;
  }
  .quick-form input {
    font-size: 14px;
  }
  .quick-foot > span {
    display: none;
  }
  .quick-foot {
    justify-content: flex-end;
  }
  .project-pick {
    min-width: 0;
    flex-basis: 100%;
  }
}
</style>
