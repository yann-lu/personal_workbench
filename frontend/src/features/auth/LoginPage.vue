<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowRight } from 'lucide-vue-next'
import { useSessionStore } from '@/stores/session'
import { useToastStore } from '@/shared/ui/toast-store'

const sessionStore = useSessionStore()
const toastStore = useToastStore()
const router = useRouter()
const route = useRoute()

const username = ref('')
const password = ref('')
const mounted = ref(false)

onMounted(() => {
  requestAnimationFrame(() => (mounted.value = true))
})

async function submit() {
  if (!username.value.trim() || !password.value) {
    toastStore.error('请填写用户名与密码')
    return
  }
  try {
    await sessionStore.login(username.value.trim(), password.value)
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/'
    router.replace(redirect)
  } catch {
    // interceptor toasts
  }
}
</script>

<template>
  <div class="relative h-full w-full overflow-hidden bg-[var(--bg-app)]">
    <!-- horizon line, the remembered moment -->
    <div class="absolute inset-x-0 top-1/2 h-px bg-[var(--border)]" />
    <div
      class="absolute left-1/2 top-1/2 h-px w-0 bg-[var(--accent)]"
      :style="mounted ? { width: '42vw', transform: 'translateX(-50%)', transition: 'width 1.4s var(--ease-view) 0.3s' } : { transform: 'translateX(-50%)' }"
    />
    <div
      v-for="i in 5"
      :key="i"
      class="absolute left-1/2 top-1/2 rounded-full bg-[var(--accent)]"
      :style="{
        width: `${6 + i * 5}px`,
        height: `${6 + i * 5}px`,
        opacity: mounted ? 0.09 - i * 0.012 : 0,
        transform: `translate(-50%,-50%) translateY(${(i - 3) * 46}px)`,
        transition: `opacity 1s ease ${0.6 + i * 0.12}s, transform 1.2s var(--ease-view) ${0.5 + i * 0.1}s`,
      }"
    />

    <div class="relative z-10 flex h-full flex-col items-center justify-center px-6">
      <div
        class="w-full max-w-[360px]"
        :style="{
          opacity: mounted ? 1 : 0,
          transform: mounted ? 'translateY(0)' : 'translateY(14px)',
          transition: 'all 0.9s var(--ease-view) 0.15s',
        }"
      >
        <div class="mb-10 text-center">
          <p class="mb-3 text-[12px] uppercase tracking-[0.28em] text-[var(--text-muted)]">Personal Workbench</p>
          <h1 class="font-display text-[44px] leading-[1.05]" style="font-weight:500">
            回到你的<br />工作台
          </h1>
        </div>

        <form class="space-y-3" @submit.prevent="submit">
          <label class="block">
            <span class="mb-1.5 block text-[12.5px] text-[var(--text-muted)]">用户名</span>
            <input
              v-model="username"
              autocomplete="username"
              class="h-11 w-full rounded-[10px] border border-[var(--border)] bg-[var(--bg-surface)] px-3.5 text-[14px] transition-all placeholder:text-[var(--text-faint)] hover:border-[var(--border-strong)] focus:border-[var(--accent)] focus:shadow-[0_0_0_3px_var(--accent-soft)]"
              placeholder="admin"
            />
          </label>
          <label class="block">
            <span class="mb-1.5 block text-[12.5px] text-[var(--text-muted)]">密码</span>
            <input
              v-model="password"
              type="password"
              autocomplete="current-password"
              class="h-11 w-full rounded-[10px] border border-[var(--border)] bg-[var(--bg-surface)] px-3.5 text-[14px] transition-all placeholder:text-[var(--text-faint)] hover:border-[var(--border-strong)] focus:border-[var(--accent)] focus:shadow-[0_0_0_3px_var(--accent-soft)]"
              placeholder="••••••••"
            />
          </label>
          <button
            type="submit"
            :disabled="sessionStore.loggingIn"
            class="group mt-3 flex h-11 w-full items-center justify-center gap-2 rounded-[10px] bg-[var(--accent)] text-[14px] font-medium text-[var(--accent-contrast)] transition-all duration-[var(--dur-micro)] hover:bg-[var(--accent-hover)] active:scale-[0.985] disabled:opacity-60"
          >
            <span v-if="!sessionStore.loggingIn">进入工作台</span>
            <span v-else>正在验证…</span>
            <ArrowRight :size="17" class="transition-transform duration-200 group-hover:translate-x-0.5" />
          </button>
        </form>

        <p class="mt-8 text-center text-[12px] text-[var(--text-faint)]">数据留在本机 · 不上传云端</p>
      </div>
    </div>
  </div>
</template>
