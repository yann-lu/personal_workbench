<script setup lang="ts">
import { nextTick, onMounted, ref } from 'vue'
import { Check, ChevronDown } from 'lucide-vue-next'
import type { Field, FieldValue } from '@/shared/types'
import { findOption } from '@/shared/lib/values'

const props = defineProps<{
  field: Field
  initial: FieldValue | undefined
}>()
const emit = defineEmits<{
  commit: [value: FieldValue]
  cancel: []
}>()

// focus 为只读虚拟列（后端无此字段类型），不应进入编辑；兜底挂载即取消
if (props.field.type === 'focus') {
  emit('cancel')
}

const inputRef = ref<HTMLInputElement | HTMLTextAreaElement | null>(null)
const rootRef = ref<HTMLElement | null>(null)
const selectOpen = ref(false)
const menuStyle = ref<Record<string, string>>({})

function positionMenu() {
  const rect = rootRef.value?.getBoundingClientRect()
  if (!rect) return
  const top = Math.min(rect.bottom + 4, window.innerHeight - 280)
  menuStyle.value = { top: `${top}px`, left: `${rect.left}px` }
}

function asInputValue(): string {
  const v = props.initial
  if (v === null || v === undefined) return ''
  if (Array.isArray(v)) return v.join(', ')
  return String(v)
}

const textValue = ref(asInputValue())
const numberValue = ref(props.initial === null || props.initial === undefined ? '' : Number(props.initial))
const dateValue = ref(typeof props.initial === 'string' ? props.initial.slice(0, 10) : '')
const selectValue = ref<string | null>(
  typeof props.initial === 'string' && props.field.type === 'select' ? props.initial : null,
)
const multiValue = ref<string[]>(Array.isArray(props.initial) ? props.initial : [])

onMounted(() => {
  nextTick(() => {
    inputRef.value?.focus()
    if (props.field.type === 'date') {
      try {
        ;(inputRef.value as HTMLInputElement).showPicker?.()
      } catch {
        // 不支持 showPicker 时退化为普通聚焦
      }
    }
  })
  if (props.field.type === 'select' || props.field.type === 'multi_select') {
    selectOpen.value = true
    nextTick(positionMenu)
  }
})

function commitText() {
  emit('commit', textValue.value)
}
function commitNumber() {
  emit('commit', numberValue.value === '' ? null : Number(numberValue.value))
}
function commitDate() {
  emit('commit', dateValue.value ? new Date(`${dateValue.value}T09:00:00`).toISOString() : null)
}
function commitSelect(optionId: string | null) {
  selectValue.value = optionId
  selectOpen.value = false
  emit('commit', optionId)
}
function toggleMulti(optionId: string) {
  if (multiValue.value.includes(optionId)) {
    multiValue.value = multiValue.value.filter((o) => o !== optionId)
  } else {
    multiValue.value = [...multiValue.value, optionId]
  }
}
function commitMulti() {
  emit('commit', multiValue.value)
}

function onKeydown(e: KeyboardEvent) {
  if (e.key === 'Escape') {
    e.stopPropagation()
    emit('cancel')
  } else if (e.key === 'Enter' && !e.shiftKey) {
    e.preventDefault()
    if (props.field.type === 'multi_select') commitMulti()
    else if (props.field.type === 'text' || props.field.type === 'longtext' || props.field.type === 'member') commitText()
    else if (props.field.type === 'number') commitNumber()
  }
}
</script>

<template>
  <div ref="rootRef" class="relative flex h-full items-center" @keydown="onKeydown" @pointerdown.stop>
    <input
      v-if="field.type === 'text' || field.type === 'longtext' || field.type === 'member'"
      ref="inputRef"
      v-model="textValue"
      class="h-full w-full rounded-[8px] border border-[var(--accent)] bg-[var(--bg-surface)] px-2 text-[13px] shadow-[0_0_0_2px_var(--accent-soft)]"
      @blur="commitText"
    />
    <input
      v-else-if="field.type === 'number'"
      ref="inputRef"
      v-model="numberValue"
      type="number"
      class="h-full w-full rounded-[8px] border border-[var(--accent)] bg-[var(--bg-surface)] px-2 text-[13px] tnum shadow-[0_0_0_2px_var(--accent-soft)]"
      @blur="commitNumber"
    />
    <input
      v-else-if="field.type === 'date'"
      ref="inputRef"
      v-model="dateValue"
      type="date"
      class="h-full w-full rounded-[8px] border border-[var(--accent)] bg-[var(--bg-surface)] px-2 text-[12.5px] shadow-[0_0_0_2px_var(--accent-soft)]"
      @change="commitDate"
      @blur="commitDate"
    />

    <button
      v-else-if="field.type === 'select'"
      class="flex h-full w-full items-center justify-between rounded-[8px] border border-[var(--accent)] bg-[var(--bg-surface)] px-2 text-[13px] shadow-[0_0_0_2px_var(--accent-soft)]"
      @click="selectOpen = true"
    >
      {{ selectValue && findOption(field, selectValue) ? findOption(field, selectValue)!.name : '请选择…' }}
      <ChevronDown :size="13" class="text-[var(--text-muted)]" />
    </button>

    <button
      v-else-if="field.type === 'multi_select'"
      class="flex h-full w-full items-center rounded-[8px] border border-[var(--accent)] bg-[var(--bg-surface)] px-2 text-[13px] shadow-[0_0_0_2px_var(--accent-soft)]"
      @click="selectOpen = !selectOpen"
    >
      {{ multiValue.length ? `已选 ${multiValue.length} 项` : '请选择…' }}
    </button>

    <Teleport v-if="selectOpen && (field.type === 'select' || field.type === 'multi_select')" to="body">
      <div class="fixed inset-0 z-[100]" @click="field.type === 'multi_select' ? (selectOpen = false) : undefined" @pointerdown.stop />
      <div
        class="fixed z-[101] max-h-[260px] w-[220px] overflow-y-auto rounded-[12px] border border-[var(--border)] bg-[var(--bg-surface)] p-1 shadow-[var(--shadow-pop)] anim-pop"
        :style="menuStyle"
      >
        <button
          v-for="option in field.options"
          :key="option.id"
          class="flex w-full items-center gap-2 rounded-[8px] px-2 h-8 text-[13px] hover:bg-[var(--bg-hover)]"
          @click="field.type === 'select' ? commitSelect(option.id) : toggleMulti(option.id)"
        >
          <span class="h-2 w-2 rounded-full" :style="{ background: `var(--tag-${option.color}-dot)` }" />
          <span class="flex-1 text-left">{{ option.name }}</span>
          <Check v-if="field.type === 'multi_select' && multiValue.includes(option.id)" :size="14" class="text-[var(--accent)]" />
        </button>
        <button
          v-if="field.type === 'select'"
          class="flex w-full items-center rounded-[8px] px-2 h-8 text-[13px] text-[var(--text-muted)] hover:bg-[var(--bg-hover)]"
          @click="commitSelect(null)"
        >
          清空
        </button>
        <button
          v-if="field.type === 'multi_select'"
          class="mt-1 h-8 w-full rounded-[8px] bg-[var(--accent)] text-[13px] text-[var(--accent-contrast)]"
          @click="commitMulti()"
        >
          确定
        </button>
      </div>
    </Teleport>
  </div>
</template>
