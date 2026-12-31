import { defineStore } from 'pinia'
import { ref } from 'vue'

/** 轻量标题缓存：由详情页写入，供顶部面包屑展示，不承担业务数据状态。 */
export const useWorkbenchMetaStore = defineStore('workbenchMeta', () => {
  const issueTitles = ref<Record<number, string>>({})

  function setIssueTitle(id: number, title: string): void {
    issueTitles.value = { ...issueTitles.value, [id]: title }
  }

  function issueTitle(id: number): string {
    return issueTitles.value[id] || ''
  }

  return { setIssueTitle, issueTitle }
})
