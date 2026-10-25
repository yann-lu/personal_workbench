<script setup lang="ts">
import { computed, ref } from 'vue'
import { Check, ChevronRight, Plus, Trash2 } from 'lucide-vue-next'
import type { Field, FieldType, ViewConfig } from '@/shared/types'
import { cloneConfig } from '@/shared/lib/view-config'
import { fieldLabel, fieldTypeLabel } from '@/entities/field/labels'
import { useFieldStore } from '@/entities/field/store'
import { useToastStore } from '@/shared/ui/toast-store'
import Dialog from '@/shared/ui/Dialog.vue'
import Input from '@/shared/ui/Input.vue'
import Button from '@/shared/ui/Button.vue'
import OptionListEditor from '@/entities/field/components/OptionListEditor.vue'

const props = defineProps<{
  projectId: string
  fields: Field[]
  view: { config: ViewConfig }
  /** 仅表格视图提供显示/隐藏勾选 */
  showVisibility?: boolean
}>()
const emit = defineEmits<{ apply: [config: ViewConfig] }>()

const fieldStore = useFieldStore()
const toastStore = useToastStore()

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

function isOptionsField(field: Field): boolean {
  return field.type === 'select' || field.type === 'multi_select'
}

/** __focus 是前端虚拟列；内置字段与虚拟列都不可删除/改名 */
function isVirtual(field: Field): boolean {
  return field.id === '__focus'
}
function canExpand(field: Field): boolean {
  return !isVirtual(field) && (isOptionsField(field) || !field.isBuiltin)
}
function canDelete(field: Field): boolean {
  return !field.isBuiltin && !isVirtual(field)
}

const expandedId = ref<string | null>(null)
function toggleExpand(field: Field) {
  if (!canExpand(field)) return
  if (expandedId.value === field.id) {
    expandedId.value = null
    return
  }
  renameValue.value = field.name
  expandedId.value = field.id
}

/** 自定义字段改名 */
const renameValue = ref('')
const savingName = ref(false)
async function saveName(field: Field) {
  const name = renameValue.value.trim()
  if (!name) {
    toastStore.error('字段名称不能为空')
    return
  }
  if (name === field.name) return
  savingName.value = true
  try {
    await fieldStore.update(props.projectId, field.id, { name })
    toastStore.success('字段已改名')
  } catch (error) {
    toastStore.error(error instanceof Error ? error.message : '改名失败')
  } finally {
    savingName.value = false
  }
}

/** 删除自定义字段 */
const removingId = ref(false)
async function removeField(field: Field) {
  removingId.value = true
  try {
    await fieldStore.remove(props.projectId, field.id)
    if (expandedId.value === field.id) expandedId.value = null
    toastStore.success('字段已删除')
  } catch (error) {
    toastStore.error(error instanceof Error ? error.message : '删除失败')
  } finally {
    removingId.value = false
  }
}

/** 新增字段 */
const CREATABLE_TYPES: { value: FieldType; label: string }[] = [
  { value: 'text', label: '文本（单行）' },
  { value: 'longtext', label: '长文本（多行）' },
  { value: 'number', label: '数字' },
  { value: 'select', label: '单选（自定义选项）' },
  { value: 'multi_select', label: '多选（自定义选项）' },
  { value: 'date', label: '日期' },
  { value: 'member', label: '人员' },
  { value: 'checkbox', label: '勾选' },
]

const createOpen = ref(false)
const newName = ref('')
const newType = ref<FieldType>('text')
const creating = ref(false)

function openCreate() {
  newName.value = ''
  newType.value = 'text'
  createOpen.value = true
}

async function confirmCreate() {
  const name = newName.value.trim()
  if (!name) {
    toastStore.error('请填写字段名称')
    return
  }
  if (creating.value) return
  creating.value = true
  try {
    const isSelectLike = newType.value === 'select' || newType.value === 'multi_select'
    const field = await fieldStore.create(props.projectId, {
      name,
      type: newType.value,
      ...(isSelectLike
        ? {
            options: [
              {
                id: `c${Date.now().toString(36)}${Math.random().toString(36).slice(2, 5)}`,
                name: '选项 1',
                color: 'gray',
              },
            ],
          }
        : {}),
    })
    createOpen.value = false
    expandedId.value = isSelectLike ? field.id : null
    toastStore.success('字段已创建')
  } catch (error) {
    toastStore.error(error instanceof Error ? error.message : '创建失败')
  } finally {
    creating.value = false
  }
}
</script>

<template>
  <div class="w-[360px] p-1">
    <p
      v-if="showVisibility"
      class="px-2 pb-1 pt-1.5 text-[12px] text-[var(--text-muted)]"
    >点击字段名可展开设置；勾选可控制列的显示/隐藏</p>

    <div class="space-y-0.5">
      <div v-for="field in fields" :key="field.id">
        <div
          class="flex w-full items-center gap-2 rounded-[8px] px-1.5 h-8 text-[13px] hover:bg-[var(--bg-hover)]"
        >
          <span
            v-if="showVisibility"
            class="flex h-4 w-4 shrink-0 cursor-pointer items-center justify-center rounded-[5px] border"
            :class="isVisible(field)
              ? 'border-[var(--accent)] bg-[var(--accent)] text-[var(--accent-contrast)]'
              : 'border-[var(--border-strong)]'"
            @click="toggle(field)"
          >
            <Check v-if="isVisible(field)" :size="11" />
          </span>

          <button
            class="flex min-w-0 flex-1 items-center gap-1.5 text-left disabled:cursor-default"
            :disabled="!canExpand(field)"
            @click="toggleExpand(field)"
          >
            <ChevronRight
              v-if="canExpand(field)"
              :size="13"
              class="shrink-0 text-[var(--text-muted)] transition-transform"
              :class="expandedId === field.id ? 'rotate-90' : ''"
            />
            <span class="truncate">{{ fieldLabel(field) }}</span>
            <span class="shrink-0 rounded-[5px] bg-[var(--bg-subtle)] px-1.5 py-px text-[10.5px] text-[var(--text-muted)]">
              {{ fieldTypeLabel(field.type) }}
            </span>
            <span
              v-if="field.isBuiltin"
              class="shrink-0 text-[10.5px] text-[var(--text-muted)]"
            >内置</span>
          </button>

          <button
            v-if="canDelete(field)"
            class="flex h-6 w-6 shrink-0 items-center justify-center rounded-[8px] text-[var(--text-muted)] hover:bg-[var(--danger)]/10 hover:text-[var(--danger)]"
            :disabled="removingId"
            title="删除字段"
            @click="removeField(field)"
          >
            <Trash2 :size="13" />
          </button>
        </div>

        <div
          v-if="canExpand(field) && expandedId === field.id"
          class="ml-5 border-l border-[var(--border)] pl-2 pr-1"
        >
          <OptionListEditor
            v-if="isOptionsField(field)"
            :project-id="projectId"
            :field="field"
          />

          <div v-if="!field.isBuiltin" class="flex items-center gap-2 py-2">
            <span class="shrink-0 text-[12px] text-[var(--text-muted)]">字段名</span>
            <Input
              v-model="renameValue"
              class="h-7 flex-1 text-[12.5px]"
              @keydown.enter="saveName(field)"
            />
            <Button
              class="h-7 px-2.5 text-[12px]"
              :disabled="savingName"
              @click="saveName(field)"
            >保存</Button>
          </div>
        </div>
      </div>
    </div>

    <button
      class="mt-1 flex h-8 w-full items-center gap-1.5 rounded-[8px] px-2 text-[13px] text-[var(--text-muted)] hover:bg-[var(--bg-hover)]"
      @click="openCreate"
    >
      <Plus :size="14" />新增字段
    </button>
  </div>

  <Dialog :open="createOpen" title="新增字段" :width="420" @close="createOpen = false">
    <div class="space-y-3">
      <div>
        <p class="pb-1.5 text-[12px] text-[var(--text-muted)]">字段名称</p>
        <Input v-model="newName" placeholder="如：所属模块、风险等级" @keydown.enter="confirmCreate" />
      </div>
      <div>
        <p class="pb-1.5 text-[12px] text-[var(--text-muted)]">字段类型</p>
        <select
          v-model="newType"
          class="h-9 w-full rounded-[8px] border border-[var(--border)] bg-[var(--bg)] px-2.5 text-[13px] outline-none focus:border-[var(--accent)]"
        >
          <option v-for="t in CREATABLE_TYPES" :key="t.value" :value="t.value">{{ t.label }}</option>
        </select>
      </div>
    </div>
    <template #footer>
      <Button @click="createOpen = false">取消</Button>
      <Button variant="primary" :disabled="creating" @click="confirmCreate">创建</Button>
    </template>
  </Dialog>
</template>
