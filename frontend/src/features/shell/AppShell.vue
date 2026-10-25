<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, watch } from 'vue'
import TopBar from './TopBar.vue'
import Sidebar from './Sidebar.vue'
import { useProjectStore } from '@/entities/project/store'
import { useSessionStore } from '@/stores/session'
import { usePomodoroStore } from '@/stores/pomodoro'
import { useMediaQuery } from '@vueuse/core'
import { useUiStore } from '@/stores/ui'
import { useToastStore } from '@/shared/ui/toast-store'

const projectStore = useProjectStore()
const sessionStore = useSessionStore()
const uiStore = useUiStore()
const pomodoroStore = usePomodoroStore()
const toastStore = useToastStore()

const isDesktop = useMediaQuery('(min-width: 1280px)')
const isTablet = useMediaQuery('(min-width: 768px)')

const collapsed = computed(() => {
  if (!isDesktop.value && isTablet.value) return true
  return uiStore.sidebarCollapsed
})

// ── 番茄钟自动流转的全局常驻提醒：Toast + 提示音（原 TimerPanel 本地消费迁移至此，页面内外都只播一次）──
let lastAutoSeq = 0
watch(
  () => pomodoroStore.lastAutoEvent,
  (event) => {
    if (!event || event.seq === lastAutoSeq) return
    lastAutoSeq = event.seq
    if (event.kind === 'focus-complete') {
      toastStore.success('专注完成，休息一下')
    } else {
      toastStore.info('休息结束')
    }
    playChime()
  },
)

// WebAudio 短提示音：三个上行音符，约 0.5s，无新依赖
// AudioContext 懒初始化（首次播放时才创建），失败静默
let audioCtx: AudioContext | null = null

function playChime(): void {
  try {
    const Ctor =
      window.AudioContext ??
      (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext
    if (!Ctor) return
    audioCtx ??= new Ctor()
    if (audioCtx.state === 'suspended') void audioCtx.resume()
    const startAt = audioCtx.currentTime + 0.02
    ;[659.25, 830.61, 987.77].forEach((freq, i) => {
      const osc = audioCtx!.createOscillator()
      const gain = audioCtx!.createGain()
      osc.type = 'sine'
      osc.frequency.value = freq
      const t0 = startAt + i * 0.13
      gain.gain.setValueAtTime(0, t0)
      gain.gain.linearRampToValueAtTime(0.16, t0 + 0.02)
      gain.gain.exponentialRampToValueAtTime(0.0001, t0 + 0.4)
      osc.connect(gain)
      gain.connect(audioCtx!.destination)
      osc.start(t0)
      osc.stop(t0 + 0.45)
    })
  } catch {
    // 音频设备不可用时静默
  }
}

onBeforeUnmount(() => {
  audioCtx?.close().catch(() => {})
  audioCtx = null
})

onMounted(async () => {
  try {
    await sessionStore.fetchMe()
    await projectStore.load()
  } catch {
    // interceptor handles
  }
})
</script>

<template>
  <div class="flex h-full flex-col bg-[var(--bg-app)]">
    <TopBar />
    <div class="flex min-h-0 flex-1">
      <Sidebar :collapsed="collapsed" :mobile="!isTablet" />
      <main class="relative min-w-0 flex-1 bg-[var(--bg-surface)] max-md:pb-16">
        <!-- :key 按 depth-0 匹配记录取键：强制跨模块导航走完整的 out-in 替换，规避无 key 时
             连续导航后 Transition 状态失步导致页面空白（项目页内子路由共享同一 key，不重挂载） -->
        <RouterView v-slot="{ Component, route }">
          <Transition name="view">
            <component :is="Component" :key="route.matched[0]?.path" />
          </Transition>
        </RouterView>
      </main>
    </div>
  </div>
</template>

<style scoped>
.view-enter-active {
  transition:
    opacity var(--dur-view) var(--ease-view),
    transform var(--dur-view) var(--ease-view);
}
.view-enter-from {
  opacity: 0;
  transform: translateY(6px);
}
.view-leave-active {
  transition: opacity 140ms var(--ease-out);
  /* 离场页脱离文档流叠在原位淡出，避免交叉过渡时两页上下堆叠跳动 */
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
}
.view-leave-to {
  opacity: 0;
}
</style>
