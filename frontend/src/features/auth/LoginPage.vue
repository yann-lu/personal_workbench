<script setup lang="ts">
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useSessionStore } from '@/stores/session'
import { useToastStore } from '@/shared/ui/toast-store'

const sessionStore = useSessionStore()
const toastStore = useToastStore()
const router = useRouter()
const route = useRoute()

const username = ref('')
const password = ref('')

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
  <div class="flex h-full">
    <!-- 左侧品牌面板：暖色渐变 + 品牌几何，桌面端展示 -->
    <div class="relative hidden w-[46%] shrink-0 overflow-hidden border-r border-[var(--border)] bg-[var(--bg-sidebar)] lg:block">
      <!-- 氛围渐变：墨绿与暖沙的柔和光斑（纯装饰，随主题取色） -->
      <div
        class="pointer-events-none absolute inset-0"
        :style="{
          background: `radial-gradient(52rem 36rem at -12% -18%, var(--accent-soft), transparent 60%),
            radial-gradient(40rem 30rem at 108% 118%, rgba(196, 148, 29, 0.1), transparent 58%)`,
        }"
      />
      <!-- 品牌四格几何放大：低透明度铺底 -->
      <svg
        class="pointer-events-none absolute -right-24 -top-24 opacity-[0.05]"
        width="480"
        height="480"
        viewBox="0 0 16 16"
        fill="none"
      >
        <rect x="1.5" y="1.5" width="5.5" height="5.5" rx="1.8" fill="currentColor" />
        <rect x="9" y="1.5" width="5.5" height="5.5" rx="1.8" fill="currentColor" />
        <rect x="1.5" y="9" width="5.5" height="5.5" rx="1.8" fill="currentColor" />
        <rect x="9" y="9" width="5.5" height="5.5" rx="1.8" fill="currentColor" />
      </svg>

      <div class="anim-view relative flex h-full flex-col px-12 pt-10 pb-10 xl:px-16">
        <div class="flex items-center gap-2.5">
          <span
            class="flex h-9 w-9 items-center justify-center rounded-[10px] bg-[var(--accent)] text-[var(--accent-contrast)] shadow-[var(--shadow-soft)]"
          >
            <svg width="17" height="17" viewBox="0 0 16 16" fill="none">
              <rect x="1.5" y="1.5" width="5.5" height="5.5" rx="1.8" fill="currentColor" opacity="0.55" />
              <rect x="9" y="1.5" width="5.5" height="5.5" rx="1.8" fill="currentColor" opacity="0.95" />
              <rect x="1.5" y="9" width="5.5" height="5.5" rx="1.8" fill="currentColor" opacity="0.95" />
              <rect x="9" y="9" width="5.5" height="5.5" rx="1.8" fill="currentColor" opacity="0.55" />
            </svg>
          </span>
          <span class="text-[16px] font-bold tracking-tight text-[var(--text-strong)]">Workbench</span>
        </div>

        <div class="mt-auto mb-auto max-w-[400px]">
          <h1 class="text-[32px] font-extrabold leading-[1.15] tracking-tight text-[var(--text-strong)]">
            把散落的事，<br />收进一张工作台。
          </h1>
          <p class="mt-4 text-[14px] leading-relaxed text-[var(--text-muted)]">
            项目、任务、能力库与收件箱，都在同一个地方。
          </p>
        </div>

        <p class="text-[12.5px] text-[var(--text-faint)]">工作台数据与本地资料按授权分开保存。</p>
      </div>
    </div>

    <!-- 右侧表单 -->
    <div class="relative flex min-w-0 flex-1 flex-col bg-[var(--bg-surface)]">
      <!-- 移动端品牌位 -->
      <div class="flex h-14 shrink-0 items-center gap-2.5 px-5 lg:hidden">
        <span
          class="flex h-8 w-8 items-center justify-center rounded-[9px] bg-[var(--accent)] text-[var(--accent-contrast)]"
        >
          <svg width="16" height="16" viewBox="0 0 16 16" fill="none">
            <rect x="1.5" y="1.5" width="5.5" height="5.5" rx="1.8" fill="currentColor" opacity="0.55" />
            <rect x="9" y="1.5" width="5.5" height="5.5" rx="1.8" fill="currentColor" opacity="0.95" />
            <rect x="1.5" y="9" width="5.5" height="5.5" rx="1.8" fill="currentColor" opacity="0.95" />
            <rect x="9" y="9" width="5.5" height="5.5" rx="1.8" fill="currentColor" opacity="0.55" />
          </svg>
        </span>
        <span class="text-[15px] font-bold tracking-tight text-[var(--text-strong)]">Workbench</span>
      </div>

      <form class="anim-view m-auto w-full max-w-[340px] px-6 pb-16 max-lg:pt-6" @submit.prevent="submit">
        <h2 class="mb-1 text-[22px] font-bold tracking-tight text-[var(--text-strong)]">欢迎回来</h2>
        <p class="mb-7 text-[13px] text-[var(--text-muted)]">登录你的工作台账号</p>

        <label class="mb-4 block">
          <span class="mb-1.5 block text-[12.5px] font-semibold text-[var(--text-strong)]">用户名</span>
          <input
            v-model="username"
            autocomplete="username"
            class="h-10 w-full rounded-[8px] border border-[var(--control-border)] bg-[var(--bg-surface)] px-3 text-[13.5px] transition-all duration-[var(--dur-micro)] ease-[var(--ease-micro)] placeholder:text-[var(--text-faint)] hover:border-[var(--border-strong)] focus:border-[var(--accent)] focus:shadow-[0_0_0_3px_var(--accent-soft)]"
            placeholder="admin"
          />
        </label>
        <label class="mb-6 block">
          <span class="mb-1.5 block text-[12.5px] font-semibold text-[var(--text-strong)]">密码</span>
          <input
            v-model="password"
            type="password"
            autocomplete="current-password"
            class="h-10 w-full rounded-[8px] border border-[var(--control-border)] bg-[var(--bg-surface)] px-3 text-[13.5px] transition-all duration-[var(--dur-micro)] ease-[var(--ease-micro)] placeholder:text-[var(--text-faint)] hover:border-[var(--border-strong)] focus:border-[var(--accent)] focus:shadow-[0_0_0_3px_var(--accent-soft)]"
            placeholder="请输入密码"
          />
        </label>
        <button
          type="submit"
          :disabled="sessionStore.loggingIn"
          class="flex h-10 w-full items-center justify-center rounded-[8px] bg-[var(--accent)] text-[13.5px] font-semibold text-[var(--accent-contrast)] shadow-[var(--shadow-soft)] transition-all duration-[var(--dur-micro)] ease-[var(--ease-micro)] hover:bg-[var(--accent-hover)] active:scale-[0.99] disabled:opacity-60"
        >
          {{ sessionStore.loggingIn ? '正在验证…' : '进入工作台' }}
        </button>
        <p class="mt-6 text-center text-[12px] text-[var(--text-faint)] lg:hidden">
          工作台数据与本地资料按授权分开保存。
        </p>
      </form>
    </div>
  </div>
</template>
