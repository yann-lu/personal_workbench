import { defineStore } from 'pinia'
import { ref } from 'vue'

const SIDEBAR_KEY = 'workbench.sidebarWidth'
const SIDEBAR_COLLAPSED_KEY = 'workbench.sidebarCollapsed'
const PROJECTS_EXPANDED_KEY = 'workbench.projectsExpanded'
const RECENT_KEY = 'workbench.recent'
const MENU_ORDER_KEY = 'workbench.menuOrder'
const MENU_HIDDEN_KEY = 'workbench.menuHidden'

function readStringArray(key: string): string[] {
  try {
    const parsed = JSON.parse(localStorage.getItem(key) || '[]')
    return Array.isArray(parsed) ? parsed.filter((v) => typeof v === 'string') : []
  } catch {
    return []
  }
}

export const useUiStore = defineStore('ui', () => {
  const sidebarWidth = ref<number>(
    Number(localStorage.getItem(SIDEBAR_KEY)) || 248,
  )
  const sidebarCollapsed = ref<boolean>(
    localStorage.getItem(SIDEBAR_COLLAPSED_KEY) === '1',
  )
  const projectsExpanded = ref<boolean>(
    localStorage.getItem(PROJECTS_EXPANDED_KEY) !== '0',
  )
  const commandPaletteOpen = ref(false)
  const recent = ref<string[]>(JSON.parse(localStorage.getItem(RECENT_KEY) || '[]'))
  // 侧栏模块自定义序与隐藏集（key 列表；空数组 = 默认序/全显示）
  const menuOrder = ref<string[]>(readStringArray(MENU_ORDER_KEY))
  const menuHidden = ref<string[]>(readStringArray(MENU_HIDDEN_KEY))

  function setSidebarWidth(width: number) {
    sidebarWidth.value = width
    localStorage.setItem(SIDEBAR_KEY, String(width))
  }
  function setSidebarCollapsed(collapsed: boolean) {
    sidebarCollapsed.value = collapsed
    localStorage.setItem(SIDEBAR_COLLAPSED_KEY, collapsed ? '1' : '0')
  }
  function toggleSidebar() {
    setSidebarCollapsed(!sidebarCollapsed.value)
  }
  function setProjectsExpanded(value: boolean) {
    projectsExpanded.value = value
    localStorage.setItem(PROJECTS_EXPANDED_KEY, value ? '1' : '0')
  }
  function openCommandPalette() {
    commandPaletteOpen.value = true
  }
  function closeCommandPalette() {
    commandPaletteOpen.value = false
  }
  function pushRecent(id: string) {
    recent.value = [id, ...recent.value.filter((r) => r !== id)].slice(0, 8)
    localStorage.setItem(RECENT_KEY, JSON.stringify(recent.value))
  }
  function setMenuOrder(order: string[]) {
    menuOrder.value = order
    localStorage.setItem(MENU_ORDER_KEY, JSON.stringify(order))
  }
  function setMenuHidden(keys: string[]) {
    menuHidden.value = keys
    localStorage.setItem(MENU_HIDDEN_KEY, JSON.stringify(keys))
  }
  function resetMenu() {
    menuOrder.value = []
    menuHidden.value = []
    localStorage.removeItem(MENU_ORDER_KEY)
    localStorage.removeItem(MENU_HIDDEN_KEY)
  }

  return {
    sidebarWidth,
    sidebarCollapsed,
    projectsExpanded,
    commandPaletteOpen,
    recent,
    menuOrder,
    menuHidden,
    setSidebarWidth,
    setSidebarCollapsed,
    toggleSidebar,
    setProjectsExpanded,
    openCommandPalette,
    closeCommandPalette,
    pushRecent,
    setMenuOrder,
    setMenuHidden,
    resetMenu,
  }
})
