import { defineStore } from 'pinia'
import { ref } from 'vue'

type ThemeMode = 'light' | 'dark'
export type SkinKey = 'pine' | 'graphite' | 'indigo' | 'blue' | 'orange' | 'rose'

const THEME_KEY = 'workbench.theme'
const SKIN_KEY = 'workbench.skin'
const SKIN_MIGRATED_KEY = 'workbench.skin.migrated'
const SKINS: SkinKey[] = ['pine', 'graphite', 'indigo', 'blue', 'orange', 'rose']

function readInitial(): ThemeMode {
  const saved = localStorage.getItem(THEME_KEY)
  if (saved === 'light' || saved === 'dark') return saved
  return window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'
}

function readSkin(): SkinKey {
  const saved = localStorage.getItem(SKIN_KEY)
  return saved && SKINS.includes(saved as SkinKey) ? (saved as SkinKey) : 'pine'
}

// 模块加载即写入，避免首帧用上默认皮肤再跳转
document.documentElement.dataset.theme = readInitial()
document.documentElement.dataset.skin = readSkin()

export const useThemeStore = defineStore('theme', () => {
  const mode = ref<ThemeMode>(readInitial())
  const skin = ref<SkinKey>(readSkin())

  function applyMode(next: ThemeMode) {
    mode.value = next
    document.documentElement.dataset.theme = next
    localStorage.setItem(THEME_KEY, next)
  }

  function applySkin(next: SkinKey) {
    skin.value = next
    document.documentElement.dataset.skin = next
    localStorage.setItem(SKIN_KEY, next)
  }

  function setSkin(next: SkinKey) {
    if (next !== skin.value) applySkin(next)
  }

  function toggle() {
    // 不用 startViewTransition：它会与路由视图过渡竞态（快速连续操作时两页重叠卡住），
    // 各表面的 transition-colors + #app 过渡已经提供平滑的主题渐变
    applyMode(mode.value === 'light' ? 'dark' : 'light')
  }

  function init() {
    // 旧版首次加载即把默认皮肤 indigo 写入 localStorage（非用户主动选择）：
    // 升级后一次性迁移到新默认 pine，之后用户显式选择的皮肤照常保留
    if (!localStorage.getItem(SKIN_MIGRATED_KEY)) {
      localStorage.setItem(SKIN_MIGRATED_KEY, '1')
      if (localStorage.getItem(SKIN_KEY) === 'indigo') {
        skin.value = 'pine'
        localStorage.removeItem(SKIN_KEY)
      }
    }
    applyMode(mode.value)
    applySkin(skin.value)
  }

  return { mode, skin, init, toggle, setSkin }
})
