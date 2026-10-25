<script setup lang="ts">
import { ref, watch } from 'vue'
import { Plus, Trash2 } from 'lucide-vue-next'
import type { Field, FieldOption, TagColor } from '@/shared/types'
import { useFieldStore } from '@/entities/field/store'
import { useToastStore } from '@/shared/ui/toast-store'

const props = defineProps<{ projectId: string; field: Field }>()

const fieldStore = useFieldStore()
const toastStore = useToastStore()

const COLORS: TagColor[] = [
  'gray', 'red', 'orange', 'amber', 'green', 'teal', 'blue', 'purple',
]

/** 仅内置 status 字段需要"默认/完成"两个角色标记 */
const rolesEnabled = props.field.isBuiltin && props.field.name === 'status'
const optionNoun = rolesEnabled ? '状态' : '选项'

interface DraftOption {
  id: string
  name: string
  color: TagColor
  role?: 'todo' | 'done'
}

const draft = ref<DraftOption[]>([])
const dirty = ref(false)
const saving = ref(false)

function resetDraft() {
  draft.value = props.field.options.map((o) => ({ ...o }))
  dirty.value = false
}

watch(() => props.field.options, resetDraft, { immediate: true })

function markDirty() {
  dirty.value = true
}

function addOption() {
  draft.value.push({
    id: `c${Date.now().toString(36)}${Math.random().toString(36).slice(2, 5)}`,
    name: `新${optionNoun}`,
    color: 'gray',
  })
  markDirty()
}

function removeOption(option: DraftOption) {
  draft.value = draft.value.filter((o) => o.id !== option.id)
  markDirty()
}

async function save() {
  if (saving.value) return
  for (const option of draft.value) {
    if (!option.name.trim()) {
      toastStore.error(`${optionNoun}名称不能为空`)
      return
    }
  }
  const options: FieldOption[] = draft.value.map((o) => ({
    id: o.id,
    name: o.name.trim(),
    color: o.color,
    ...(rolesEnabled && o.role ? { role: o.role } : {}),
  }))
  saving.value = true
  try {
    await fieldStore.update(props.projectId, props.field.id, { options })
    dirty.value = false
    toastStore.success(`${optionNoun}已更新`)
  } catch (error) {
    toastStore.error(error instanceof Error ? error.message : `${optionNoun}保存失败`)
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <div class="py-1">
    <div class="space-y-0.5">
      <div
        v-for="option in draft"
        :key="option.id"
        class="group/row flex items-center gap-1.5 rounded-[8px] px-1 py-0.5 hover:bg-[var(--bg-hover)]"
      >
        <span
          class="h-2.5 w-2.5 shrink-0 rounded-full"
          :style="{ background: `var(--tag-${option.color}-dot)` }"
        />
        <input
          v-model="option.name"
          class="h-6 min-w-0 flex-1 rounded-[5px] bg-transparent px-1 text-[12.5px] outline-none focus:bg-[var(--bg-subtle)]"
          :disabled="saving"
          @input="markDirty"
        />
        <span
          v-if="rolesEnabled && option.role === 'todo'"
          class="shrink-0 rounded-[5px] bg-[var(--bg-subtle)] px-1.5 py-px text-[10px] text-[var(--text-muted)]"
        >默认</span>
        <span
          v-else-if="rolesEnabled && option.role === 'done'"
          class="shrink-0 rounded-[5px] bg-[var(--accent-soft)] px-1.5 py-px text-[10px] text-[var(--accent)]"
        >完成</span>

        <div class="group/colors flex shrink-0 items-center gap-0.5">
          <span
            v-for="color in COLORS"
            :key="color"
            class="h-3 w-3 cursor-pointer rounded-full border transition-transform hover:scale-110"
            :class="option.color === color
              ? 'border-[var(--text)] ring-1 ring-[var(--border-strong)]'
              : 'border-transparent opacity-0 group-hover/row:opacity-100'"
            :style="{ background: `var(--tag-${color}-dot)` }"
            @click="option.color = color; markDirty()"
          />
        </div>

        <button
          class="flex h-5 w-5 shrink-0 items-center justify-center rounded-[5px] text-[var(--text-muted)] hover:bg-[var(--danger)]/10 hover:text-[var(--danger)] disabled:opacity-30 disabled:hover:bg-transparent disabled:hover:text-[var(--text-muted)]"
          :disabled="(rolesEnabled && !!option.role) || saving"
          :title="rolesEnabled && option.role ? '默认与完成状态不可删除' : `删除${optionNoun}`"
          @click="removeOption(option)"
        >
          <Trash2 :size="12" />
        </button>
      </div>
    </div>

    <button
      class="mt-0.5 flex h-7 w-full items-center gap-1 rounded-[8px] px-1.5 text-[12.5px] text-[var(--text-muted)] hover:bg-[var(--bg-hover)]"
      :disabled="saving"
      @click="addOption"
    >
      <Plus :size="13" />新增{{ optionNoun }}
    </button>

    <div v-if="dirty" class="mt-1.5 flex items-center justify-end gap-2 border-t border-[var(--border)] pt-1.5">
      <button
        class="h-6 rounded-[5px] px-2.5 text-[12px] text-[var(--text-muted)] hover:bg-[var(--bg-hover)]"
        :disabled="saving"
        @click="resetDraft"
      >取消</button>
      <button
        class="h-6 rounded-[5px] bg-[var(--accent)] px-2.5 text-[12px] font-medium text-[var(--accent-contrast)] hover:bg-[var(--accent-hover)] disabled:opacity-50"
        :disabled="saving"
        @click="save"
      >{{ saving ? '保存中…' : '保存' }}</button>
    </div>
  </div>
</template>
