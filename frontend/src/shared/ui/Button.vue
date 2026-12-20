<script setup lang="ts">
import { computed } from 'vue'
import { Loader2 } from 'lucide-vue-next'

type Variant = 'primary' | 'secondary' | 'ghost' | 'danger' | 'subtle' | 'outline'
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
    'inline-flex shrink-0 items-center justify-center gap-1.5 font-medium select-none rounded-[8px] transition-all duration-[var(--dur-micro)] ease-[var(--ease-micro)] active:scale-[0.98] disabled:opacity-45 disabled:pointer-events-none whitespace-nowrap [&>svg]:shrink-0'
  const sizes: Record<Size, string> = {
    sm: 'h-7 px-2.5 text-[12px]',
    md: 'h-9 px-3.5 text-[13px]',
    icon: 'h-8 w-8',
  }
  const variants: Record<Variant, string> = {
    primary:
      'shadow-[var(--shadow-soft)] bg-[var(--accent)] text-[var(--accent-contrast)] hover:bg-[var(--accent-hover)]',
    secondary:
      'bg-[var(--bg-surface)] border border-[var(--control-border)] text-[var(--text)] hover:border-[var(--border-strong)] hover:bg-[var(--bg-subtle)]',
    outline:
      'bg-transparent border border-[var(--border-strong)] text-[var(--text-muted)] hover:text-[var(--text)] hover:bg-[var(--bg-hover)]',
    subtle: 'bg-[var(--bg-subtle)] text-[var(--text)] hover:bg-[var(--bg-hover)]',
    ghost: 'text-[var(--text-muted)] hover:bg-[var(--bg-hover)] hover:text-[var(--text)]',
    danger: 'bg-[var(--danger)] text-white hover:opacity-90',
  }
  return `${base} ${sizes[props.size]} ${variants[props.variant]}`
})
</script>

<template>
  <button :type="type" :class="classes" :disabled="disabled || loading">
    <Loader2 v-if="loading" :size="15" class="shrink-0 animate-spin" />
    <slot v-else name="icon" />
    <slot />
  </button>
</template>
