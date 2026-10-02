<script setup lang="ts">
import { computed } from 'vue'
import { format } from 'date-fns'
import type { Field, FieldValue } from '@/shared/types'
import Tag from '@/shared/ui/Tag.vue'
import { findOption, isEmptyValue } from '@/shared/lib/values'

const props = defineProps<{ field: Field; value: FieldValue | undefined }>()

const formatted = computed(() => {
  if (isEmptyValue(props.value)) return ''
  if (props.field.type === 'date') {
    const d = new Date(String(props.value))
    return Number.isNaN(d.getTime()) ? '' : format(d, 'yyyy/MM/dd')
  }
  if (props.field.type === 'number') {
    return typeof props.value === 'number' ? props.value.toString() : String(props.value)
  }
  return null
})

const optionIds = computed(() => (Array.isArray(props.value) ? props.value : props.value ? [String(props.value)] : []))
</script>

<template>
  <span class="flex min-w-0 items-center gap-1">
    <template v-if="field.type === 'select' || field.type === 'multi_select'">
      <template v-for="id in optionIds" :key="id">
        <Tag
          v-if="findOption(field, id)"
          :color="findOption(field, id)!.color"
          :label="findOption(field, id)!.name"
        />
      </template>
    </template>
    <span
      v-else-if="formatted !== null"
      class="truncate tnum"
      :class="field.type === 'date' ? 'text-[12.5px]' : ''"
    >{{ formatted }}</span>
    <span v-else class="truncate">{{ value as string }}</span>
  </span>
</template>
