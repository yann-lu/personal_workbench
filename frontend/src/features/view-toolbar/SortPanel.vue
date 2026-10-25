<script setup lang="ts">
import { Plus, X, ArrowUp, ArrowDown } from 'lucide-vue-next'
import { computed, ref } from 'vue'
import type { Field, View, ViewConfig } from '@/shared/types'
import { cloneConfig } from '@/shared/lib/view-config'
import { fieldLabel } from '@/entities/field/labels'

const props = defineProps<{ fields: Field[]; view: View }>()
const emit = defineEmits<{ apply: [config: ViewConfig] }>()

const draft = ref(cloneConfig(props.view.config))
const selectedField = ref<string>(props.fields[0]?.id ?? '')

function emitApply() {
  emit('apply', cloneConfig(draft.value))
}
function add() {
  if (!selectedField.value) return
  draft.value.sorts.push({ fieldId: selectedField.value, dir: 'asc' })
  emitApply()
}
function remove(index: number) {
  draft.value.sorts.splice(index, 1)
  emitApply()
}
function toggleDir(index: number) {
  const rule = draft.value.sorts[index]
  rule.dir = rule.dir === 'asc' ? 'desc' : 'asc'
  emitApply()
}
const fieldName = computed(
  () => (id: string) => {
    const field = props.fields.find((f) => f.id === id)
    return field ? fieldLabel(field) : id
  },
)
</script>

<template>
  <div class="p-2">
    <p class="px-1 pb-2 text-[12px] text-[var(--text-muted)]">排序规则（自上而下优先级）</p>
    <div v-for="(rule, i) in draft.sorts" :key="i" class="mb-1.5 flex items-center gap-1.5">
      <button
        class="flex h-8 flex-1 items-center gap-1.5 rounded-[8px] bg-[var(--bg-subtle)] px-2 text-[13px]"
        @click="toggleDir(i)"
      >
        <ArrowUp v-if="rule.dir === 'asc'" :size="14" />
        <ArrowDown v-else :size="14" />
        {{ fieldName(rule.fieldId) }}
      </button>
      <button class="rounded-[8px] p-1.5 text-[var(--text-muted)] hover:bg-[var(--bg-hover)]" @click="remove(i)">
        <X :size="14" />
      </button>
    </div>
    <div class="flex items-center gap-1.5 pt-1">
      <select v-model="selectedField" class="h-8 flex-1 rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)] px-2 text-[13px]">
        <option v-for="field in fields" :key="field.id" :value="field.id">{{ fieldLabel(field) }}</option>
      </select>
      <button class="flex h-8 w-8 items-center justify-center rounded-[8px] bg-[var(--accent)] text-[var(--accent-contrast)]" @click="add">
        <Plus :size="15" />
      </button>
    </div>
  </div>
</template>
