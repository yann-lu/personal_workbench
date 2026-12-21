<script setup lang="ts">
import { computed } from 'vue'
import { format, parseISO } from 'date-fns'
import { Star, Trash2 } from 'lucide-vue-next'
import type { Capability } from '@/entities/capability/types'
import Tag from '@/shared/ui/Tag.vue'
import { STATUS_META, TYPE_META } from './meta'

const props = withDefaults(
  defineProps<{
    capability: Capability
    selectable?: boolean
    selected?: boolean
  }>(),
  { selectable: false, selected: false },
)
const emit = defineEmits<{
  open: []
  favorite: []
  delete: []
  toggleSelect: []
}>()

const typeMeta = computed(() => TYPE_META[props.capability.type])
const statusMeta = computed(() => STATUS_META[props.capability.status])
const updated = computed(() => {
  try {
    return format(parseISO(props.capability.updatedAt), 'MM-dd HH:mm')
  } catch {
    return ''
  }
})
</script>

<template>
  <article
    tabindex="0" @keydown.enter.self="selectable ? emit('toggleSelect') : emit('open')" class="group flex min-w-0 shadow-[var(--shadow-soft)] cursor-pointer flex-col rounded-[12px] border bg-[var(--bg-surface)] p-4 transition-all duration-[var(--dur-micro)] ease-[var(--ease-micro)] hover:-translate-y-0.5 hover:shadow-md"
    :class="
      selected
        ? 'border-[var(--accent)] bg-[var(--accent-soft)]'
        : 'border-[var(--border)] hover:border-[var(--border-strong)]'
    "
    @click="selectable ? emit('toggleSelect') : emit('open')"
  >
    <div class="flex items-center gap-2">
      <input
        v-if="selectable"
        type="checkbox"
        class="accent-[var(--accent)]"
        :checked="selected"
        aria-label="选择"
        @click.stop="emit('toggleSelect')"
      />
      <Tag :color="typeMeta.color" :label="typeMeta.label" />
      <span class="inline-flex items-center gap-1 text-[11.5px] text-[var(--text-muted)]">
        <span
          class="h-1.5 w-1.5 rounded-full"
          :style="{ background: `var(--tag-${statusMeta.color}-dot)` }"
        />
        {{ statusMeta.label }}
      </span>
      <template v-if="!selectable">
        <button
          class="ml-auto -mr-1 rounded-[6px] p-1 transition-colors hover:bg-[var(--bg-hover)]"
          :aria-label="capability.favorite ? '取消收藏' : '收藏'"
          @click.stop="emit('favorite')"
        >
          <Star
            :size="15"
            :class="capability.favorite ? 'fill-[var(--warning)] text-[var(--warning)]' : 'text-[var(--text-faint)]'"
          />
        </button>
        <button
          class="-mr-1 rounded-[6px] p-1 text-[var(--text-faint)] transition-colors hover:bg-[var(--bg-hover)] hover:text-[var(--danger)]"
          aria-label="删除"
          @click.stop="emit('delete')"
        >
          <Trash2 :size="14" />
        </button>
      </template>
    </div>

    <h3 class="mt-2 truncate text-[14.5px] font-semibold text-[var(--text-strong)]">
      {{ capability.name }}
    </h3>
    <p class="mt-1 line-clamp-2 min-h-[34px] text-[12.5px] leading-relaxed text-[var(--text-muted)]">
      {{ capability.summary || '还没有写用途' }}
    </p>

    <div class="mt-2 flex min-h-[20px] flex-wrap items-center gap-1.5">
      <span
        v-for="tag in capability.tags.slice(0, 3)"
        :key="tag"
        class="rounded-[5px] bg-[var(--bg-subtle)] px-1.5 py-0.5 text-[11.5px] text-[var(--text-muted)]"
      >
        #{{ tag }}
      </span>
      <span v-if="capability.tags.length > 3" class="text-[11.5px] text-[var(--text-faint)]">
        +{{ capability.tags.length - 3 }}
      </span>
    </div>

    <div class="mt-auto flex items-center gap-2 pt-3 text-[11.5px] text-[var(--text-faint)]">
      <span>{{ updated }}</span>
      <span v-if="capability.lastInstalledAt" class="ml-auto text-[var(--success)]">已安装过</span>
    </div>
  </article>
</template>
