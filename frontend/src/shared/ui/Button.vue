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
    'inline-flex items-center justify-center gap-1.5 font-medium select-none rounded-[9px] transition-all duration-[var(--dur-micro)] ease-[var(--ease-micro)] active:scale-[0.97] disabled:opacity-45 disabled:pointer-events-none whitespace-nowrap'
  const sizes: Record<Size, string> = {
    sm: 'h-7 px-2.5 text-[12.5px]',
    md: 'h-9 px-4 text-[13.5px]',
    icon: 'h-8 w-8',
  }
  const variants: Record<Variant, string> = {
    primary:
      'bg-[var(--accent)] text-[var(--accent-contrast)] hover:bg-[var(--accent-hover)] shadow-[0_1px_2px_rgba(0,0,0,0.12),0_4px_12px_rgba(79,70,229,0.25)]',
    secondary:
      'bg-[var(--bg-surface)] border border-[var(--control-border)] text-[var(--text)] hover:border-[var(--accent)] hover:bg-[var(--accent-soft)] shadow-[0_1px_2px_rgba(0,0,0,0.05)]',
    outline:
      'bg-transparent border border-[var(--border-strong)] text-[var(--text-muted)] hover:text-[var(--text)] hover:border-[var(--accent)] hover:bg-[var(--accent-soft)]',
    subtle: 'bg-[var(--bg-inline)] text-[var(--text)] hover:bg-[var(--bg-hover)]',
    ghost: 'text-[var(--text-muted)] hover:bg-[var(--bg-hover)] hover:text-[var(--text)]',
    danger: 'bg-[var(--danger)] text-white hover:brightness-110 shadow-[0_2px_8px_rgba(220,38,38,0.3)]',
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
