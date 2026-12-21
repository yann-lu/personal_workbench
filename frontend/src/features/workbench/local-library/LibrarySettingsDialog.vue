<script setup lang="ts">
import { ref, watch } from 'vue'
import Dialog from '@/shared/ui/Dialog.vue'
import type { LocalRoot } from '@/shared/lib/desktop'

const props = defineProps<{
  open: boolean
  roots: LocalRoot[]
  busy: boolean
}>()

const emit = defineEmits<{
  close: []
  add: [kind: 'work' | 'study', excludes: string[]]
  updateExcludes: [id: string, excludes: string[]]
  revoke: [id: string]
}>()

const kind = ref<'work' | 'study'>('work')
const excludes = ref('')

watch(
  () => props.open,
  (value) => {
    if (value) {
      kind.value = 'work'
      excludes.value = ''
    }
  },
)

function rules(text: string) {
  return text
    .split('\n')
    .map((item) => item.trim())
    .filter(Boolean)
}
</script>

<template>
  <Dialog :open="open" title="目录管理" @close="emit('close')">
    <aside class="space-y-5">
      <section>
        <h3 class="text-sm font-semibold">新增授权</h3>
        <p class="mt-1 text-xs text-muted">通过系统目录选择器添加工作/学习文件夹；编辑与新建笔记仅写回授权目录内文件。</p>
        <div class="mt-3 flex flex-wrap gap-2">
          <select v-model="kind" class="rounded-lg border px-3 py-2 text-sm" aria-label="目录类型">
            <option value="work">工作</option>
            <option value="study">学习</option>
          </select>
          <button
            type="button"
            class="rounded-lg bg-accent px-4 py-2 text-sm text-[var(--accent-contrast)]"
            :disabled="busy"
            @click="emit('add', kind, rules(excludes))"
          >
            选择目录
          </button>
        </div>
        <textarea
          v-model="excludes"
          class="mt-3 w-full rounded-lg border p-2 text-sm"
          rows="2"
          placeholder="新建时可填排除规则（相对路径，每行一项）"
        />
      </section>
      <section class="space-y-3">
        <h3 class="text-sm font-semibold">已授权</h3>
        <article v-for="root in roots" :key="root.id" class="rounded-xl border p-3">
          <div class="flex items-center gap-2">
            <strong>{{ root.name }}</strong>
            <span class="text-xs text-muted">{{ root.kind === 'work' ? '工作' : '学习' }}</span>
            <button type="button" class="ml-auto text-xs text-[var(--danger)]" @click="emit('revoke', root.id)">
              撤销
            </button>
          </div>
          <label class="mt-2 block text-xs text-muted">
            排除规则
            <textarea
              :key="root.id + root.excludes.join(',')"
              :value="root.excludes.join('\n')"
              rows="2"
              class="mt-1 w-full rounded-lg border p-2 text-sm"
              @change="emit('updateExcludes', root.id, rules(($event.target as HTMLTextAreaElement).value))"
            />
          </label>
        </article>
        <p v-if="!roots.length" class="text-sm text-muted">尚未授权任何目录。</p>
      </section>
    </aside>
  </Dialog>
</template>