import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import {
  convertInboxItem,
  createInboxItem,
  listInbox,
  removeInboxItem,
  renameInboxItem,
} from './api'
import type { InboxItem } from './types'

/**
 * 收件箱实体 store：侧栏徽章与收件箱页共享同一份 items，
 * 增 / 删 / 转都在本地同步列表，侧栏计数无需重新请求。
 * GET /api/inbox 只返回未 done 条目，所以 items.length 即未处理数。
 */
export const useInboxStore = defineStore('inbox', () => {
  const items = ref<InboxItem[]>([])
  const loaded = ref(false)

  const count = computed(() => items.value.length)

  async function fetch(force = false): Promise<InboxItem[]> {
    if (loaded.value && !force) return items.value
    items.value = await listInbox()
    loaded.value = true
    return items.value
  }

  async function capture(title: string): Promise<InboxItem> {
    const item = await createInboxItem(title)
    items.value = [item, ...items.value]
    return item
  }

  async function rename(id: string, title: string): Promise<void> {
    await renameInboxItem(id, title)
    const item = items.value.find((i) => i.id === id)
    if (item) item.title = title
  }

  async function remove(id: string): Promise<void> {
    await removeInboxItem(id)
    items.value = items.value.filter((i) => i.id !== id)
  }

  /** 转为项目下任务，返回新任务 id；条目随即从列表消失 */
  async function convert(id: string, projectId: string): Promise<string> {
    const { taskId } = await convertInboxItem(id, projectId)
    items.value = items.value.filter((i) => i.id !== id)
    return taskId
  }

  return { items, loaded, count, fetch, capture, rename, remove, convert }
})
