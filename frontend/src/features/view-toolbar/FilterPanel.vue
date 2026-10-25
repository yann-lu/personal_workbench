<script setup lang="ts">
import { Plus, Trash2 } from 'lucide-vue-next'
import { computed, ref } from 'vue'
import type {
  Field,
  FilterOp,
  View,
  ViewConfig,
} from '@/shared/types'
import { cloneConfig } from '@/shared/lib/view-config'
import { fieldLabel } from '@/entities/field/labels'

const props = defineProps<{ fields: Field[]; view: View }>()
const emit = defineEmits<{ apply: [config: ViewConfig] }>()

const draft = ref(cloneConfig(props.view.config))

const opLabels: Record<FilterOp, string> = {
  eq: '等于',
  ne: '不等于',
  contains: '包含',
  notContains: '不包含',
  in: '属于',
  notIn: '不属于',
  isEmpty: '为空',
  gt: '大于',
  lt: '小于',
  dateBetween: '介于日期',
  dateWithin: '日期在',
}
const allOps = Object.keys(opLabels) as FilterOp[]

function opsFor(field: Field): FilterOp[] {
  if (field.type === 'number') return ['eq', 'ne', 'gt', 'lt', 'isEmpty']
  if (field.type === 'date') return ['dateWithin', 'dateBetween', 'gt', 'lt', 'eq', 'isEmpty']
  if (field.type === 'select') return ['eq', 'ne', 'isEmpty', 'in', 'notIn']
  if (field.type === 'multi_select') return ['contains', 'notContains', 'isEmpty']
  return ['contains', 'notContains', 'eq', 'ne', 'isEmpty']
}

function addCondition() {
  const field = props.fields.find((f) => !(f.isBuiltin && f.name === 'title')) ?? props.fields[0]
  if (!field) return
  draft.value.filters.conditions.push({
    fieldId: field.id,
    op: opsFor(field)[0],
    value: field.type === 'date' ? 'thisWeek' : '',
  })
  emitApply()
}
function removeCondition(index: number) {
  draft.value.filters.conditions.splice(index, 1)
  emitApply()
}
function onFieldChange(index: number, fieldId: string) {
  const field = props.fields.find((f) => f.id === fieldId)
  const cond = draft.value.filters.conditions[index]
  cond.fieldId = fieldId
  cond.op = field ? opsFor(field)[0] : cond.op
  cond.value = field?.type === 'date' ? 'thisWeek' : ''
  emitApply()
}
function emitApply() {
  emit('apply', cloneConfig(draft.value))
}
function needsValue(op: FilterOp): boolean {
  return op !== 'isEmpty'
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
    <div class="flex items-center gap-1.5 px-1 pb-2">
      <p class="flex-1 text-[12px] text-[var(--text-muted)]">满足以下条件</p>
      <button
        class="rounded-[8px] px-2 h-6 text-[12px] font-medium"
        :class="draft.filters.conjunction === 'and' ? 'bg-[var(--accent-soft)] text-[var(--accent)]' : 'text-[var(--text-muted)]'"
        @click="draft.filters.conjunction = 'and'; emitApply()"
      >
        且 AND
      </button>
      <button
        class="rounded-[8px] px-2 h-6 text-[12px] font-medium"
        :class="draft.filters.conjunction === 'or' ? 'bg-[var(--accent-soft)] text-[var(--accent)]' : 'text-[var(--text-muted)]'"
        @click="draft.filters.conjunction = 'or'; emitApply()"
      >
        或 OR
      </button>
    </div>

    <div v-for="(cond, i) in draft.filters.conditions" :key="i" class="mb-1.5 space-y-1">
      <div class="flex items-center gap-1.5">
        <select
          class="h-8 w-[112px] shrink-0 rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)] px-1.5 text-[12.5px]"
          :value="cond.fieldId"
          @change="onFieldChange(i, ($event.target as HTMLSelectElement).value)"
        >
          <option v-for="field in fields" :key="field.id" :value="field.id">{{ fieldLabel(field) }}</option>
        </select>
        <select
          v-model="cond.op"
          class="h-8 flex-1 rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)] px-1.5 text-[12.5px]"
          @change="emitApply()"
        >
          <option v-for="op in opsFor(fields.find((f) => f.id === cond.fieldId)!)" :key="op" :value="op">
            {{ opLabels[op] }}
          </option>
        </select>
        <button class="rounded-[8px] p-1.5 text-[var(--text-muted)] hover:bg-[var(--bg-hover)] hover:text-[var(--danger)]" @click="removeCondition(i)">
          <Trash2 :size="14" />
        </button>
      </div>
      <div v-if="needsValue(cond.op)" class="pl-1">
        <select
          v-if="cond.op === 'dateWithin'"
          v-model="cond.value"
          class="h-8 w-full rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)] px-2 text-[12.5px]"
          @change="emitApply()"
        >
          <option value="today">今天</option>
          <option value="thisWeek">本周</option>
          <option value="thisMonth">本月</option>
        </select>
        <select
          v-else-if="fields.find((f) => f.id === cond.fieldId)?.type === 'select'"
          :value="String(cond.value ?? '')"
          class="h-8 w-full rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)] px-2 text-[12.5px]"
          @change="cond.value = ($event.target as HTMLSelectElement).value; emitApply()"
        >
          <option value="" disabled>选择选项</option>
          <option v-for="opt in fields.find((f) => f.id === cond.fieldId)?.options ?? []" :key="opt.id" :value="opt.id">
            {{ opt.name }}
          </option>
        </select>
        <input
          v-else
          :value="String(cond.value ?? '')"
          class="h-8 w-full rounded-[8px] border border-[var(--border)] bg-[var(--bg-surface)] px-2 text-[12.5px]"
          @input="cond.value = ($event.target as HTMLInputElement).value"
          @change="emitApply()"
        />
      </div>
    </div>

    <button
      class="mt-1 flex h-8 w-full items-center justify-center gap-1.5 rounded-[8px] text-[12.5px] text-[var(--accent)] hover:bg-[var(--accent-soft)]"
      @click="addCondition"
    >
      <Plus :size="14" /> 添加条件
    </button>
    <p v-if="draft.filters.conditions.length === 0" class="pt-2 text-center text-[12px] text-[var(--text-faint)]">
      暂无筛选条件
    </p>
  </div>
</template>
