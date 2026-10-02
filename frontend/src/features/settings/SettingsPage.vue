<script setup lang="ts">
import { Monitor, Moon, Sun } from 'lucide-vue-next'
import { useThemeStore } from '@/stores/theme'
import { useSessionStore } from '@/stores/session'

const themeStore = useThemeStore()
const sessionStore = useSessionStore()

const themes = [
  { key: 'light' as const, label: '浅色', icon: Sun },
  { key: 'dark' as const, label: '深色', icon: Moon },
]
</script>

<template>
  <div class="h-full overflow-y-auto">
    <div class="mx-auto max-w-[640px] px-8 py-12 anim-view">
      <h2 class="text-[28px] mb-1">设置</h2>
      <p class="text-[13.5px] text-[var(--text-muted)] mb-10">偏好只保存在这台设备上。</p>

      <section class="mb-10">
        <h3 class="mb-3 text-[14px] font-semibold">外观</h3>
        <div class="grid grid-cols-2 gap-3">
          <button
            v-for="theme in themes"
            :key="theme.key"
            class="flex items-center gap-3 rounded-[14px] border p-4 text-left transition-all duration-[var(--dur-micro)] active:scale-[0.98]"
            :class="
              themeStore.mode === theme.key
                ? 'border-[var(--accent)] bg-[var(--accent-soft)] shadow-[0_0_0_1px_var(--accent)]'
                : 'border-[var(--border)] bg-[var(--bg-surface)] hover:bg-[var(--bg-subtle)]'
            "
            @click="themeStore.mode !== theme.key && themeStore.toggle()"
          >
            <component :is="theme.icon" :size="18" />
            <div>
              <p class="text-[13.5px] font-medium">{{ theme.label }}</p>
              <p class="text-[12px] text-[var(--text-muted)]">
                {{ themeStore.mode === theme.key ? '当前使用' : '点击切换' }}
              </p>
            </div>
          </button>
        </div>
      </section>

      <section>
        <h3 class="mb-3 text-[14px] font-semibold">账户</h3>
        <div class="rounded-[14px] border border-[var(--border)] bg-[var(--bg-surface)] p-4">
          <div class="flex items-center gap-3">
            <div class="flex h-10 w-10 items-center justify-center rounded-full bg-[var(--accent-soft)] text-[15px] font-semibold text-[var(--accent)]">
              {{ (sessionStore.user?.nickname || sessionStore.user?.username || 'U').slice(0, 1) }}
            </div>
            <div>
              <p class="text-[13.5px] font-medium">{{ sessionStore.user?.nickname || sessionStore.user?.username }}</p>
              <p class="text-[12px] text-[var(--text-muted)]">@{{ sessionStore.user?.username }}</p>
            </div>
            <span class="flex-1" />
            <Monitor :size="15" class="text-[var(--text-faint)]" />
            <span class="text-[12px] text-[var(--text-faint)]">本地单机</span>
          </div>
        </div>
      </section>
    </div>
  </div>
</template>
