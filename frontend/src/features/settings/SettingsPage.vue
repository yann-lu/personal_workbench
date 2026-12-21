<script setup lang="ts">
import { computed } from 'vue'
import { Check, ChevronDown, ChevronUp, Eye, EyeOff, Monitor, Moon, Sun } from 'lucide-vue-next'
import { useThemeStore, type SkinKey } from '@/stores/theme'
import { useUiStore } from '@/stores/ui'
import { useSessionStore } from '@/stores/session'
import { MODULE_DEFS, sortModules, UNHIDABLE_KEYS, type MenuModuleKey } from '@/shared/lib/menu'

const themeStore = useThemeStore()
const uiStore = useUiStore()
const sessionStore = useSessionStore()

const themes = [
  { key: 'light' as const, label: '浅色', icon: Sun },
  { key: 'dark' as const, label: '深色', icon: Moon },
]

// 强调色皮肤：色值固定取当前模式下的实际颜色（选择器不在皮肤作用域内）
const skins: Array<{ key: SkinKey; label: string; light: string; dark: string; checkLight: string; checkDark: string }> = [
  { key: 'pine', label: '松墨', light: '#007b70', dark: '#57d6be', checkLight: '#ffffff', checkDark: '#0f2418' },
  { key: 'graphite', label: '石墨', light: '#26231f', dark: '#ebe8e3', checkLight: '#ffffff', checkDark: '#172631' },
  { key: 'indigo', label: '靛紫', light: '#535ecf', dark: '#7b85e8', checkLight: '#ffffff', checkDark: '#10132e' },
  { key: 'blue', label: '海蓝', light: '#2b67a8', dark: '#5f9fd4', checkLight: '#ffffff', checkDark: '#0c2136' },
  { key: 'orange', label: '暖橙', light: '#c25a1c', dark: '#ec8a4c', checkLight: '#ffffff', checkDark: '#2a1408' },
  { key: 'rose', label: '玫红', light: '#bf3f6c', dark: '#e4779f', checkLight: '#ffffff', checkDark: '#2c0d18' },
]

function swatchColor(s: (typeof skins)[number]): string {
  return themeStore.mode === 'dark' ? s.dark : s.light
}
function swatchCheck(s: (typeof skins)[number]): string {
  return themeStore.mode === 'dark' ? s.checkDark : s.checkLight
}

// ── 侧栏菜单：排序（上下移）+ 显隐；与 Sidebar 共用 shared/lib/menu 的模块定义 ──
/** 完整行序 = 用户自定义序（menuOrder，空则默认序），隐藏模块也在列表里（变暗、可找回） */
const menuRows = computed(() => sortModules([...MODULE_DEFS], uiStore.menuOrder))

function isModuleHidden(key: string): boolean {
  return uiStore.menuHidden.includes(key)
}

function moveModule(key: MenuModuleKey, dir: -1 | 1): void {
  const keys = menuRows.value.map((row) => row.key)
  const from = keys.indexOf(key)
  const to = from + dir
  if (from < 0 || to < 0 || to >= keys.length) return
  ;[keys[from], keys[to]] = [keys[to], keys[from]]
  uiStore.setMenuOrder(keys)
}

function toggleModuleHidden(key: MenuModuleKey): void {
  const next = new Set(uiStore.menuHidden)
  if (next.has(key)) next.delete(key)
  else next.add(key)
  uiStore.setMenuHidden([...next])
}
</script>

<template>
  <div class="h-full overflow-y-auto">
    <div class="page anim-view">
      <header><h1>设置</h1><p>外观与菜单偏好保存在当前设备上。</p></header>
      <div class="grid items-start gap-5 lg:grid-cols-2">
        <div class="grid gap-5">
      <!-- 外观：主题预览卡（卡片自身不在主题作用域内，两套色板在 scoped CSS 中硬编码） -->
      <section class="panel">
        <h3 class="mb-4 text-[15px] font-semibold text-[var(--text-muted)]">外观</h3>
        <div class="grid grid-cols-2 gap-3">
          <button
            v-for="theme in themes"
            :key="theme.key"
            type="button"
            class="theme-preview overflow-hidden rounded-[8px] border text-left transition-all duration-[var(--dur-micro)] ease-[var(--ease-micro)] active:scale-[0.98]"
            :class="[
              theme.key === 'dark' ? 'pv-dark' : 'pv-light',
              themeStore.mode === theme.key
                ? theme.key === 'dark'
                  ? 'ring-2 ring-[#57524a]'
                  : 'ring-2 ring-[var(--border-strong)]'
                : '',
            ]"
            @click="themeStore.mode !== theme.key && themeStore.toggle()"
          >
            <!-- 迷你界面缩影：侧栏 + 顶栏 + 两行内容 -->
            <div class="flex h-[92px] gap-1.5 p-2">
              <div class="bg-[#142c38] flex w-[26%] flex-col gap-1 rounded-[5px] p-1.5">
                <span class="bg-[#57dfbf] h-[5px] w-3/4 rounded-[2px]" />
                <span class="pv-ink-2 h-[5px] w-1/2 rounded-[2px]" />
                <span class="pv-ink-2 mt-auto h-[5px] w-2/3 rounded-[2px]" />
              </div>
              <div class="flex flex-1 flex-col gap-1.5">
                <div class="pv-fill flex h-[18px] items-center gap-1 rounded-[5px] px-1.5">
                  <span class="pv-ink h-[6px] w-[6px] rounded-[2px]" />
                  <span class="pv-ink-2 h-[5px] w-[40%] rounded-[2px]" />
                </div>
                <div class="pv-fill flex flex-1 flex-col justify-center gap-1.5 rounded-[5px] px-1.5">
                  <div class="flex items-center gap-1">
                    <span class="pv-ink h-[6px] w-[6px] rounded-[2px]" />
                    <span class="pv-ink h-[5px] w-2/3 rounded-[2px]" />
                  </div>
                  <div class="flex items-center gap-1">
                    <span class="pv-ink-2 h-[6px] w-[6px] rounded-[2px]" />
                    <span class="pv-ink-2 h-[5px] w-1/2 rounded-[2px]" />
                  </div>
                </div>
              </div>
            </div>
            <!-- 标签行 -->
            <div class="pv-label flex items-center gap-1.5 px-3 py-2">
              <component :is="theme.icon" :size="14" class="pv-name" />
              <span class="pv-name text-[13px] font-semibold">{{ theme.label }}</span>
              <span class="pv-hint ml-auto text-[12px]">
                {{ themeStore.mode === theme.key ? '当前使用' : '点击切换' }}
              </span>
            </div>
          </button>
        </div>
      </section>

      <!-- 强调色：作用于主按钮、选中态、对勾、链接与日历今天标记 -->
      <section class="panel">
        <h3 class="mb-4 text-[15px] font-semibold text-[var(--text-muted)]">强调色</h3>
        <div class="grid grid-cols-3 sm:grid-cols-6 gap-2">
          <button
            v-for="s in skins"
            :key="s.key"
            type="button"
            class="flex flex-col items-center gap-1.5 rounded-[8px] py-1 transition-colors hover:bg-[var(--bg-hover)]"
            @click="themeStore.setSkin(s.key)"
          >
            <span
              class="flex h-9 w-9 items-center justify-center rounded-full transition-transform duration-[var(--dur-micro)] ease-[var(--ease-micro)] active:scale-90"
              :class="themeStore.skin === s.key
                ? 'ring-2 ring-[var(--border-strong)] ring-offset-2 ring-offset-[var(--bg-app)]'
                : ''"
              :style="{ background: swatchColor(s) }"
            >
              <Check v-if="themeStore.skin === s.key" :size="15" :style="{ color: swatchCheck(s) }" />
            </span>
            <span
              class="text-[11px]"
              :class="themeStore.skin === s.key ? 'font-semibold text-[var(--text-strong)]' : 'text-[var(--text-muted)]'"
            >
              {{ s.label }}
            </span>
          </button>
        </div>
      </section>

      </div>
      <div class="grid gap-5">
      <!-- 侧栏菜单：排序 + 显隐（设置不可隐藏，它是找回隐藏模块的入口） -->
      <section class="panel">
        <h3 class="mb-4 text-[15px] font-bold text-[var(--text-muted)]">侧栏菜单</h3>
        <div class="rounded-[12px] border border-[var(--border)] bg-[var(--bg-subtle)]">
          <div
            v-for="(mod, index) in menuRows"
            :key="mod.key"
            class="flex items-center gap-3 border-b border-[var(--border)] px-4 py-2.5 transition-opacity duration-[var(--dur-micro)] last:border-b-0"
            :class="isModuleHidden(mod.key) ? 'opacity-45' : ''"
          >
            <component :is="mod.icon" :size="15" class="shrink-0 text-[var(--text-muted)]" />
            <span class="min-w-0 flex-1 truncate text-[13px] text-[var(--text)]">{{ mod.name }}</span>
            <div class="flex shrink-0 items-center gap-0.5">
              <button
                type="button"
                class="rounded-[6px] p-1.5 text-[var(--text-muted)] transition-colors hover:bg-[var(--bg-hover)] hover:text-[var(--text)] disabled:opacity-30 disabled:hover:bg-transparent disabled:hover:text-[var(--text-muted)]"
                :disabled="index === 0"
                :title="index === 0 ? '已经在最上面' : '上移'"
                @click="moveModule(mod.key, -1)"
              >
                <ChevronUp :size="15" />
              </button>
              <button
                type="button"
                class="rounded-[6px] p-1.5 text-[var(--text-muted)] transition-colors hover:bg-[var(--bg-hover)] hover:text-[var(--text)] disabled:opacity-30 disabled:hover:bg-transparent disabled:hover:text-[var(--text-muted)]"
                :disabled="index === menuRows.length - 1"
                :title="index === menuRows.length - 1 ? '已经在最下面' : '下移'"
                @click="moveModule(mod.key, 1)"
              >
                <ChevronDown :size="15" />
              </button>
              <button
                type="button"
                class="rounded-[6px] p-1.5 text-[var(--text-muted)] transition-colors hover:bg-[var(--bg-hover)] hover:text-[var(--text)] disabled:opacity-30 disabled:hover:bg-transparent disabled:hover:text-[var(--text-muted)]"
                :disabled="UNHIDABLE_KEYS.has(mod.key)"
                :title="UNHIDABLE_KEYS.has(mod.key) ? '设置不能隐藏' : isModuleHidden(mod.key) ? '显示该模块' : '隐藏该模块'"
                @click="toggleModuleHidden(mod.key)"
              >
                <Eye v-if="!isModuleHidden(mod.key)" :size="15" />
                <EyeOff v-else :size="15" />
              </button>
            </div>
          </div>
          <p class="flex items-center justify-between gap-3 border-t border-[var(--border)] px-4 py-3 text-[12px] text-[var(--text-faint)]">
            <span>用箭头调整顺序，点眼睛隐藏模块（仅本设备生效）。</span>
            <button
              type="button"
              class="shrink-0 font-medium text-[var(--accent)] transition-colors hover:underline"
              @click="uiStore.resetMenu()"
            >
              恢复默认
            </button>
          </p>
        </div>
      </section>

      <!-- 账户 -->
      <section class="panel">
        <h3 class="mb-4 text-[15px] font-bold text-[var(--text-muted)]">账户</h3>
        <div class="rounded-[12px] border border-[var(--border)] bg-[var(--bg-subtle)]">
          <div class="flex items-center gap-3 px-4 py-3">
            <div class="flex h-9 w-9 items-center justify-center rounded-full bg-[var(--bg-surface)] text-[13px] font-semibold text-[var(--text-strong)]">
              {{ (sessionStore.user?.nickname || sessionStore.user?.username || 'U').slice(0, 1) }}
            </div>
            <div>
              <p class="text-[13px] font-semibold text-[var(--text-strong)]">{{ sessionStore.user?.nickname || sessionStore.user?.username }}</p>
              <p class="text-[12px] text-[var(--text-muted)]">@{{ sessionStore.user?.username }}</p>
            </div>
            <span class="flex-1" />
            <Monitor :size="14" class="text-[var(--text-faint)]" />
            <span class="text-[12px] text-[var(--text-faint)]">本地单机</span>
          </div>
        </div>
      </section>
      </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
/*
  主题预览卡：卡片自身不在任何主题作用域内，因此两套观感都用固定色值。
  结构类（pv-fill / pv-ink / pv-ink-2 / pv-label / pv-name / pv-hint）随
  .pv-light / .pv-dark 切换到对应主题的实际取色。
*/
.theme-preview.pv-light {
  background: #ffffff;
  border-color: var(--border);
}
.theme-preview.pv-dark {
  background: #172631;
  border-color: rgba(244, 241, 236, 0.09);
}
.theme-preview.pv-light:hover {
  border-color: var(--border-strong);
}
.theme-preview.pv-dark:hover {
  border-color: #57524a;
}

.pv-light .pv-fill {
  background: #f0f4f6;
}
.pv-dark .pv-fill {
  background: #203541;
}
.pv-light .pv-ink {
  background: #344958;
}
.pv-dark .pv-ink {
  background: #eff7fa;
}
.pv-light .pv-ink-2 {
  background: #344958;
  opacity: 0.55;
}
.pv-dark .pv-ink-2 {
  background: #a0b6c3;
}

.pv-label {
  border-top: 1px solid;
}
.pv-light .pv-label {
  border-color: var(--border);
}
.pv-dark .pv-label {
  border-color: rgba(244, 241, 236, 0.09);
}
.pv-light .pv-name {
  color: #344958;
}
.pv-dark .pv-name {
  color: #eff7fa;
}
.pv-light .pv-hint {
  color: #344958;
  opacity: 0.6;
}
.pv-dark .pv-hint {
  color: #a0b6c3;
}
</style>
