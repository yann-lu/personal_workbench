<script setup lang="ts">
import { computed } from 'vue'
import { Loader2 } from 'lucide-vue-next'

type Variant = 'primary' | 'secondary' | 'ghost' | 'danger' | 'subtle'
type Size = 'sm' | 'md' | 'icon'

const props = withDefaults(
  defineProps<{
    variant?: Variant
    size?: Size
    loading?: boolean
    disabled?: boolean
    type?: 'button' | 'submit'
  }>(),
  {
    variant: 'secondary',
    size: 'md',
    loading: false,
    disabled: false,
    type: 'button',
  },
)

const classes = computed(() => {
  const base =
    'inline-flex items-center justify-center gap-1.5 font-medium select-none rounded-[10px] transition-all duration-[var(--dur-micro)] ease-[var(--ease-micro)] active:scale-[0.97] disabled:opacity-50 disabled:pointer-events-none whitespace-nowrap'
  const sizes: Record<Size, string> = {
    sm: 'h-7 px-2.5 text-[13px]',
    md: 'h-9 px-3.5 text-[13.5px]',
    icon: 'h-8 w-8',
  }
  const variants: Record<Variant, string> = {
    primary:
      'bg-[var(--accent)] text-[var(--accent-contrast)] hover:bg-[var(--accent-hover)] shadow-[0_1px_2px_rgba(0,0,0,0.08)]',
    secondary:
      'bg-[var(--bg-surface)] border border-[var(--border)] text-[var(--text)] hover:bg-[var(--bg-subtle)]',
    subtle: 'bg-[var(--bg-subtle)] text-[var(--text)] hover:bg-[var(--bg-hover)]',
    ghost: 'text-[var(--text)] hover:bg-[var(--bg-hover)]',
    danger: 'bg-[var(--danger)] text-white hover:opacity-90',
  }
  return `${base} ${sizes[props.size]} ${variants[props.variant]}`
})
</script>

<template>
  <button :type="type" :class="classes" :disabled="disabled || loading">
    <Loader2 v-if="loading" :size="15" class="animate-spin" />
    <slot v-else name="icon" />
    <span v-if="$slots.default"><slot /></span>
  </button>
</template>
