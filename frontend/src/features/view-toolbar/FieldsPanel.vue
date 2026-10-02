<script setup lang="ts">
import { computed } from 'vue'
import { Check } from 'lucide-vue-next'
import type { Field, ViewConfig } from '@/shared/types'
import { cloneConfig } from '@/shared/lib/view-config'

const props = defineProps<{ fields: Field[]; view: { config: ViewConfig } }>()
const emit = defineEmits<{ apply: [config: ViewConfig] }>()

const titleId = computed(
  () => props.fields.find((f) => f.isBuiltin && f.name === 'title')?.id ?? 'title',
)

function isVisible(field: Field): boolean {
  if (field.id === titleId.value) return true
  const visible = props.view.config.visibleFields
  if (!visible || visible.length === 0) return !field.hiddenDefault
  return visible.includes(field.id)
}

function toggle(field: Field) {
  if (field.id === titleId.value) return
  const next = cloneConfig(props.view.config)
  const current = new Set(
    next.visibleFields && next.visibleFields.length > 0
      ? next.visibleFields
      : props.fields.filter((f) => !f.hiddenDefault).map((f) => f.id),
  )
  if (current.has(field.id)) current.delete(field.id)
  else current.add(field.id)
  next.visibleFields = [...current]
  emit('apply', next)
}
</script>

<template>
  <div class="p-1">
    <p class="px-2 py-1.5 text-[12px] text-[var(--text-muted)]">显示的字段</p>
    <button
      v-for="field in fields"
      :key="field.id"
      class="flex w-full items-center gap-2 rounded-[8px] px-2 h-8 text-[13px] hover:bg-[var(--bg-hover)] disabled:opacity-50"
      :disabled="field.id === titleId"
      @click="toggle(field)"
    >
      <span
        class="flex h-4 w-4 items-center justify-center rounded-[4px] border"
        :class="isVisible(field) ? 'border-[var(--accent)] bg-[var(--accent)] text-white' : 'border-[var(--border-strong)]'"
      >
        <Check v-if="isVisible(field)" :size="11" />
      </span>
      <span class="flex-1 text-left">{{ field.id === titleId ? '任务名' : field.name }}</span>
    </button>
  </div>
</template>
