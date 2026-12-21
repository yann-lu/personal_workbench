<script setup lang="ts">
import { ChevronRight, FileText, Folder } from 'lucide-vue-next'
import type { LocalTreeNode } from '@/shared/lib/desktop'

const props = defineProps<{
  node: LocalTreeNode
  depth: number
  selectedId: string | null
  expanded: Set<string>
}>()

const emit = defineEmits<{
  select: [id: string]
  toggle: [path: string]
}>()

const key = props.node.relativePath || props.node.name

function onClick() {
  if (props.node.type === 'file' && props.node.id) emit('select', props.node.id)
  else emit('toggle', key)
}
</script>

<template>
  <div>
    <button
      type="button"
      class="tree-row"
      :class="{ active: node.type === 'file' && node.id === selectedId }"
      :style="{ paddingLeft: `${8 + depth * 14}px` }"
      @click="onClick"
    >
      <ChevronRight
        v-if="node.type === 'folder'"
        :size="14"
        class="chevron"
        :class="{ open: expanded.has(key) }"
      />
      <span v-else class="chevron-spacer" />
      <Folder v-if="node.type === 'folder'" :size="15" class="icon folder" />
      <FileText v-else :size="15" class="icon file" />
      <span class="label">{{ node.type === 'file' ? node.title || node.name : node.name }}</span>
    </button>
    <div v-if="node.type === 'folder' && expanded.has(key) && node.children?.length">
      <NoteTreeNode
        v-for="child in node.children"
        :key="child.relativePath"
        :node="child"
        :depth="depth + 1"
        :selected-id="selectedId"
        :expanded="expanded"
        @select="emit('select', $event)"
        @toggle="emit('toggle', $event)"
      />
    </div>
  </div>
</template>

<style scoped>
.tree-row {
  display: flex;
  width: 100%;
  align-items: center;
  gap: 6px;
  min-height: 32px;
  padding-right: 8px;
  border-radius: 8px;
  font-size: 13px;
  text-align: left;
  color: var(--text-primary);
}
.tree-row:hover {
  background: var(--bg-hover);
}
.tree-row.active {
  background: var(--accent-soft);
  color: var(--accent);
  font-weight: 600;
}
.chevron {
  flex-shrink: 0;
  transition: transform 0.15s ease;
  color: var(--text-muted);
}
.chevron.open {
  transform: rotate(90deg);
}
.chevron-spacer {
  width: 14px;
  flex-shrink: 0;
}
.icon.file {
  color: var(--accent);
}
.icon.folder {
  color: var(--text-muted);
}
.label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>