import { defineStore } from 'pinia'
import { ref } from 'vue'

const SIDEBAR_KEY = 'workbench.sidebarWidth'
const SIDEBAR_COLLAPSED_KEY = 'workbench.sidebarCollapsed'
const RECENT_KEY = 'workbench.recent'

export const useUiStore = defineStore('ui', () => {
  const sidebarWidth = ref<number>(
    Number(localStorage.getItem(SIDEBAR_KEY)) || 248,
  )
  const sidebarCollapsed = ref<boolean>(
    localStorage.getItem(SIDEBAR_COLLAPSED_KEY) === '1',
  )
  const commandPaletteOpen = ref(false)
  const recent = ref<string[]>(JSON.parse(localStorage.getItem(RECENT_KEY) || '[]'))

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

  return {
    sidebarWidth,
    sidebarCollapsed,
    commandPaletteOpen,
    recent,
    setSidebarWidth,
    setSidebarCollapsed,
    toggleSidebar,
    openCommandPalette,
    closeCommandPalette,
    pushRecent,
  }
})
