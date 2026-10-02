<script setup lang="ts">
import { nextTick, onBeforeUnmount, ref } from 'vue'
import { Check, ChevronDown, Plus } from 'lucide-vue-next'
import type { Field, FieldValue } from '@/shared/types'

const props = defineProps<{
  field: Field
  summary: string
  value: FieldValue | undefined
}>()
const emit = defineEmits<{ set: [value: FieldValue] }>()

const open = ref(false)
const rootRef = ref<HTMLElement | null>(null)
const menuStyle = ref<Record<string, string>>({})

const textValue = ref('')
const numberValue = ref<string>('')
const dateValue = ref('')
const selectValue = ref<string | null>(null)
const multiValue = ref<string[]>([])

function syncDraft() {
  const v = props.value
  textValue.value = typeof v === 'string' ? v : ''
  numberValue.value = typeof v === 'number' ? String(v) : ''
  dateValue.value = typeof v === 'string' && props.field.type === 'date' ? v.slice(0, 10) : ''
  selectValue.value = props.field.type === 'select' && typeof v === 'string' ? v : null
  multiValue.value = Array.isArray(v) ? v : []
}

async function toggle() {
  syncDraft()
  open.value = !open.value
  if (open.value) {
    await nextTick()
    const rect = rootRef.value?.getBoundingClientRect()
    if (rect) {
      menuStyle.value = {
        top: `${Math.min(rect.bottom + 6, window.innerHeight - 240)}px`,
        left: `${rect.left}px`,
      }
    }
  }
}

function commit(v: FieldValue) {
  open.value = false
  emit('set', v)
}
function commitText() {
  commit(textValue.value)
}
function commitNumber() {
  commit(numberValue.value === '' ? null : Number(numberValue.value))
}
function commitDate() {
  commit(dateValue.value ? new Date(`${dateValue.value}T09:00:00`).toISOString() : null)
}
function toggleMulti(id: string) {
  if (multiValue.value.includes(id)) multiValue.value = multiValue.value.filter((o) => o !== id)
  else multiValue.value = [...multiValue.value, id]
}

function onDocPointer(e: PointerEvent) {
  const target = e.target as Node
  const menuEl = document.getElementById(`field-menu-${props.field.id}`)
  if (rootRef.value?.contains(target) || menuEl?.contains(target)) return
  open.value = false
}
function onKey() {
  if (open.value && props.field.type !== 'select' && props.field.type !== 'multi_select') {
    // noop
  }
}

function watchers() {
  if (open.value) {
    document.addEventListener('pointerdown', onDocPointer, true)
  } else {
    document.removeEventListener('pointerdown', onDocPointer, true)
  }
}
import { watch } from 'vue'
watch(open, watchers)
onBeforeUnmount(() => document.removeEventListener('pointerdown', onDocPointer, true))
void onKey
</script>

<template>
  <div ref="rootRef" class="relative">
    <button
      class="flex min-h-[30px] w-full items-center gap-1.5 rounded-[8px] px-2 text-[13px] transition-colors"
      :class="summary ? 'bg-[var(--bg-subtle)] hover:bg-[var(--bg-hover)] text-[var(--text)]' : 'text-[var(--text-faint)] hover:bg-[var(--bg-hover)]'"
      @click="toggle"
    >
      <Plus v-if="!summary" :size="13" />
      <span class="truncate flex-1 text-left">{{ summary || '添加' }}</span>
      <ChevronDown v-if="summary" :size="12" class="opacity-60" />
    </button>

    <Teleport to="body">
      <div
        v-if="open"
        :id="`field-menu-${field.id}`"
        class="fixed z-[130] w-[260px] rounded-[14px] border border-[var(--border)] bg-[var(--bg-surface)] p-2 shadow-[var(--shadow-pop)] anim-pop"
        :style="menuStyle"
      >
        <input
          v-if="field.type === 'text' || field.type === 'longtext' || field.type === 'member'"
          v-model="textValue"
          class="field-input"
          @keydown.enter="commitText"
          @blur="commitText"
        />
        <input
          v-else-if="field.type === 'number'"
          v-model="numberValue"
          type="number"
          class="field-input tnum"
          @keydown.enter="commitNumber"
          @blur="commitNumber"
        />
        <input
          v-else-if="field.type === 'date'"
          v-model="dateValue"
          type="date"
          class="field-input"
          @change="commitDate"
        />

        <div v-else-if="field.type === 'select'" class="max-h-[240px] overflow-y-auto">
          <button
            v-for="option in field.options"
            :key="option.id"
            class="flex w-full items-center gap-2 rounded-[8px] px-2 h-8 text-[13px] hover:bg-[var(--bg-hover)]"
            @click="commit(option.id)"
          >
            <span class="h-2 w-2 rounded-full" :style="{ background: `var(--tag-${option.color}-dot)` }" />
            <span class="flex-1 text-left">{{ option.name }}</span>
            <Check v-if="selectValue === option.id" :size="14" class="text-[var(--accent)]" />
          </button>
          <button class="mt-1 h-8 w-full rounded-[8px] text-[12.5px] text-[var(--text-muted)] hover:bg-[var(--bg-hover)]" @click="commit(null)">
            清空
          </button>
        </div>

        <div v-else-if="field.type === 'multi_select'" class="max-h-[240px] overflow-y-auto">
          <button
            v-for="option in field.options"
            :key="option.id"
            class="flex w-full items-center gap-2 rounded-[8px] px-2 h-8 text-[13px] hover:bg-[var(--bg-hover)]"
            @click="toggleMulti(option.id)"
          >
            <span class="h-2 w-2 rounded-full" :style="{ background: `var(--tag-${option.color}-dot)` }" />
            <span class="flex-1 text-left">{{ option.name }}</span>
            <Check v-if="multiValue.includes(option.id)" :size="14" class="text-[var(--accent)]" />
          </button>
          <button class="mt-1 h-8 w-full rounded-[8px] bg-[var(--accent)] text-[13px] text-[var(--accent-contrast)]" @click="commit(multiValue)">
            确定
          </button>
        </div>
      </div>
    </Teleport>
  </div>
</template>

<style scoped>
.field-input {
  width: 100%;
  height: 34px;
  border-radius: 9px;
  border: 1px solid var(--border);
  background: var(--bg-surface);
  padding: 0 10px;
  font-size: 13px;
}
.field-input:focus {
  border-color: var(--accent);
  box-shadow: 0 0 0 3px var(--accent-soft);
  outline: none;
}
</style>
