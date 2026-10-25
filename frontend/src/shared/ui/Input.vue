<script setup lang="ts">
import { computed } from 'vue'

const props = withDefaults(
  defineProps<{
    modelValue: string
    placeholder?: string
    disabled?: boolean
    type?: string
    mono?: boolean
  }>(),
  { disabled: false, type: 'text', mono: false },
)
const emit = defineEmits<{
  'update:modelValue': [value: string]
  keydown: [event: KeyboardEvent]
}>()

const cls = computed(
  () =>
    `w-full h-9 rounded-[8px] bg-[var(--bg-surface)] border border-[var(--control-border)] px-3 text-[13px] transition-all duration-[var(--dur-micro)] ease-[var(--ease-micro)] placeholder:text-[var(--text-faint)] hover:border-[var(--border-strong)] focus:border-[var(--accent)] focus:shadow-[0_0_0_3px_var(--accent-soft)] disabled:opacity-50 ${
      props.mono ? 'font-mono text-[12px]' : ''
    }`,
)
</script>

<template>
  <input
    :type="type"
    :value="modelValue"
    :placeholder="placeholder"
    :disabled="disabled"
    :class="cls"
    @input="emit('update:modelValue', ($event.target as HTMLInputElement).value)"
    @keydown="emit('keydown', $event)"
  />
</template>
