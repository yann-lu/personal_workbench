<script setup lang="ts">
import { computed } from 'vue'
import type { Field, View, ViewConfig } from '@/shared/types'
import { cloneConfig } from '@/shared/lib/view-config'
import { Check } from 'lucide-vue-next'
import { fieldLabel } from '@/entities/field/labels'

const props = defineProps<{ fields: Field[]; view: View }>()
const emit = defineEmits<{ apply: [config: ViewConfig] }>()

const groupable = computed(() =>
  props.fields.filter((f) => ['select', 'multi_select', 'text', 'member', 'number', 'date'].includes(f.type)),
)

function choose(fieldId: string | null) {
  const next = cloneConfig(props.view.config)
  next.groupBy = fieldId
  next.groupCollapsed = []
  emit('apply', next)
}
</script>

<template>
  <div class="p-1">
    <p class="px-2 py-1.5 text-[12px] text-[var(--text-muted)]">按字段分组</p>
    <button
      class="flex w-full items-center gap-2 rounded-[8px] px-2 h-8 text-[13px] hover:bg-[var(--bg-hover)]"
      @click="choose(null)"
    >
      <span class="flex-1 text-left">不分组</span>
      <Check v-if="view.config.groupBy === null" :size="14" class="text-[var(--accent)]" />
    </button>
    <button
      v-for="field in groupable"
      :key="field.id"
      class="flex w-full items-center gap-2 rounded-[8px] px-2 h-8 text-[13px] hover:bg-[var(--bg-hover)]"
      @click="choose(field.id)"
    >
      <span class="flex-1 text-left">{{ fieldLabel(field) }}</span>
      <Check v-if="view.config.groupBy === field.id" :size="14" class="text-[var(--accent)]" />
    </button>
  </div>
</template>
