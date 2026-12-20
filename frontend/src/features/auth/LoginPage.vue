<script setup lang="ts">
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useSessionStore } from '@/stores/session'
import Landscape from '@/shared/ui/Landscape.vue'

const sessionStore = useSessionStore()
const error = ref('')
const router = useRouter()
const route = useRoute()

const username = ref('')
const password = ref('')

async function submit() {
  if (!username.value.trim() || !password.value) {
    error.value = '请填写用户名与密码'
    return
  }
  error.value = ''
  try {
    await sessionStore.login(username.value.trim(), password.value)
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/'
    router.replace(redirect)
  } catch {
    error.value = '登录失败，请检查账号、密码或网络连接'
  }
}
</script>

<template>
  <div class="grid min-h-full place-items-center bg-app p-5">
    <div class="grid w-full max-w-[930px] overflow-hidden rounded-3xl border border-line bg-surface shadow-[var(--shadow-pop)] md:grid-cols-2">
      <div class="relative flex flex-col overflow-hidden bg-[var(--sky)] p-7 md:min-h-[540px] md:p-11">
        <div class="flex items-center gap-3 text-xl font-extrabold text-strong">
          <img src="/favicon.svg" width="36" height="36" alt="" />Workbench
        </div>
        <div class="mt-20 hidden md:block">
          <h1 class="text-[32px] font-bold leading-snug">今天，从这里开始。</h1>
          <p class="mt-3 text-muted">在一个地方跟进任务、需求和问题。</p>
        </div>
        <Landscape class="absolute right-0 bottom-0 hidden w-[820px] max-w-none md:block" />
      </div>
      <form class="anim-view m-auto w-full p-8 lg:p-16" @submit.prevent="submit">
        <h2 class="mb-1 text-[22px] font-bold tracking-tight text-[var(--text-strong)]">欢迎回来</h2>
        <p class="mb-7 text-[13px] text-[var(--text-muted)]">登录你的工作台账号</p>

        <label class="mb-4 block">
          <span class="mb-1.5 block text-[12.5px] font-semibold text-[var(--text-strong)]">用户名</span>
          <input
            v-model="username"
            autocomplete="username"
            class="h-11 w-full rounded-[8px] border border-[var(--control-border)] bg-[var(--bg-surface)] px-3 text-[13.5px] transition-all duration-[var(--dur-micro)] ease-[var(--ease-micro)] placeholder:text-[var(--text-faint)] hover:border-[var(--border-strong)] focus:border-[var(--accent)] focus:shadow-[0_0_0_3px_var(--accent-soft)]"
            placeholder="请输入用户名"
          />
        </label>
        <label class="mb-6 block">
          <span class="mb-1.5 block text-[12.5px] font-semibold text-[var(--text-strong)]">密码</span>
          <input
            v-model="password"
            type="password"
            autocomplete="current-password"
            class="h-11 w-full rounded-[8px] border border-[var(--control-border)] bg-[var(--bg-surface)] px-3 text-[13.5px] transition-all duration-[var(--dur-micro)] ease-[var(--ease-micro)] placeholder:text-[var(--text-faint)] hover:border-[var(--border-strong)] focus:border-[var(--accent)] focus:shadow-[0_0_0_3px_var(--accent-soft)]"
            placeholder="请输入密码"
          />
        </label>
        <button
          type="submit"
          :disabled="sessionStore.loggingIn"
          class="flex h-11 w-full items-center justify-center rounded-[8px] bg-[var(--accent)] text-[13.5px] font-semibold text-[var(--accent-contrast)] shadow-[var(--shadow-soft)] transition-all duration-[var(--dur-micro)] ease-[var(--ease-micro)] hover:bg-[var(--accent-hover)] active:scale-[0.99] disabled:opacity-60"
        >
          {{ sessionStore.loggingIn ? '正在验证…' : '进入工作台' }}
        </button>
        <p v-if="error" role="alert" class="mt-4 text-sm text-danger">{{ error }}</p>
      </form>
    </div>
  </div>
</template>
