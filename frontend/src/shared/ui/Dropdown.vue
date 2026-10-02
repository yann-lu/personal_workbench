<script setup lang="ts">
import Popover from './Popover.vue'

export interface DropdownItem {
  key: string
  label: string
  icon?: unknown
  danger?: boolean
  disabled?: boolean
  divider?: boolean
}

withDefaults(
  defineProps<{
    open: boolean
    items?: DropdownItem[]
    placement?: 'bottom-start' | 'bottom-end' | 'top-start' | 'top-end' | 'right-start'
    width?: number
  }>(),
  { placement: 'bottom-start', width: 188 },
)
const emit = defineEmits<{
  close: []
  select: [key: string]
}>()

function choose(item: DropdownItem) {
  if (item.disabled) return
  emit('select', item.key)
  emit('close')
}
</script>

<template>
  <Popover :open="open" :placement="placement" :width="width" @close="emit('close')">
    <template #trigger>
      <slot name="trigger" />
    </template>
    <div v-if="$slots.default">
      <slot />
    </div>
    <template v-else>
      <div
        v-for="item in items"
        :key="item.key"
      >
        <div v-if="item.divider" class="my-1 h-px bg-[var(--border)] mx-1" />
        <button
          v-else
          class="flex w-full items-center gap-2 rounded-[8px] px-2.5 h-8 text-[13px] text-left transition-colors duration-[var(--dur-micro)]"
          :class="[
            item.danger ? 'text-[var(--danger)] hover:bg-[var(--danger)]/10' : 'text-[var(--text)] hover:bg-[var(--bg-hover)]',
            item.disabled ? 'opacity-40 pointer-events-none' : '',
          ]"
          @click="choose(item)"
        >
          <component :is="item.icon" v-if="item.icon" :size="15" />
          <span>{{ item.label }}</span>
        </button>
      </div>
    </template>
  </Popover>
</template>
