import { defineStore } from 'pinia'
import { ref } from 'vue'

type ThemeMode = 'light' | 'dark'
const THEME_KEY = 'workbench.theme'

function readInitial(): ThemeMode {
  const saved = localStorage.getItem(THEME_KEY)
  if (saved === 'light' || saved === 'dark') return saved
  return window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'
}

export const useThemeStore = defineStore('theme', () => {
  const mode = ref<ThemeMode>(readInitial())

  function apply(next: ThemeMode) {
    mode.value = next
    document.documentElement.dataset.theme = next
    localStorage.setItem(THEME_KEY, next)
  }

  function toggle() {
    const next: ThemeMode = mode.value === 'light' ? 'dark' : 'light'
    const doc = document as Document & {
      startViewTransition?: (cb: () => void) => void
    }
    if (typeof doc.startViewTransition === 'function' && !window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
      doc.startViewTransition(() => apply(next))
    } else {
      apply(next)
    }
  }

  function init() {
    apply(mode.value)
  }

  return { mode, init, toggle }
})
