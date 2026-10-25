import type { Component } from 'vue'
import {
  Briefcase,
  Code,
  ListChecks,
  LoaderPinwheel,
  NotebookPen,
  Settings,
  Target,
  Timer,
} from 'lucide-vue-next'

/**
 * 侧栏模块定义（Sidebar 渲染与设置页「侧栏菜单」管理共用的单一来源）。
 * 排序/隐藏配置以 key 持久化在 localStorage（stores/ui.ts），新增模块时在此追加即被两端识别。
 */

/** 侧栏模块 key */
export type MenuModuleKey =
  | 'tasks'
  | 'journal'
  | 'habits'
  | 'problems'
  | 'jobs'
  | 'pomodoro'
  | 'wheel'
  | 'settings'

export interface ModuleDef {
  key: MenuModuleKey
  name: string
  icon: Component
}

/** 模块定义与默认顺序（默认序 = 未自定义时的展示序） */
export const MODULE_DEFS: readonly ModuleDef[] = [
  { key: 'tasks', name: '任务', icon: ListChecks },
  { key: 'journal', name: '复盘', icon: NotebookPen },
  { key: 'habits', name: '习惯', icon: Target },
  { key: 'problems', name: '刷题', icon: Code },
  { key: 'jobs', name: '求职', icon: Briefcase },
  { key: 'pomodoro', name: '专注', icon: Timer },
  { key: 'wheel', name: '转盘', icon: LoaderPinwheel },
  { key: 'settings', name: '设置', icon: Settings },
]

/** 不可隐藏的模块：设置是找回隐藏模块与调整顺序的唯一入口 */
export const UNHIDABLE_KEYS: ReadonlySet<MenuModuleKey> = new Set(['settings'])

/**
 * 按 menuOrder 排序；未入序的 key（新装用户/新增模块）按默认顺序排在已排序项之后，
 * 与 item 在 items 里的相对顺序保持一致
 */
export function sortModules<T extends { key: string }>(items: readonly T[], order: string[]): T[] {
  const rank = (key: string): number => {
    const i = order.indexOf(key)
    return i === -1 ? order.length + items.findIndex((item) => item.key === key) : i
  }
  return [...items].sort((a, b) => rank(a.key) - rank(b.key))
}
