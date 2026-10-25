import { useRouter } from 'vue-router'
import type { ID } from '@/shared/types'
import { usePomodoroStore } from '@/stores/pomodoro'
import { useToastStore } from '@/shared/ui/toast-store'

/**
 * 一键发起某任务的专注（表格行 / 看板卡片 / 任务详情共用）。
 * 行为约定：
 * - 本地已有进行中的会话（phase 非 idle）：不发起请求，提示后带用户去专注页处理
 * - 否则调用 startFocus；失败（含 409 已有会话）由 http 层统一报错，这里不重复弹错、不跳转
 */
export function useStartFocus() {
  const pomodoroStore = usePomodoroStore()
  const toastStore = useToastStore()
  const router = useRouter()

  async function startFocusFor(taskId: ID): Promise<void> {
    if (pomodoroStore.phase !== 'idle') {
      toastStore.info('已有进行中的专注')
    } else {
      try {
        await pomodoroStore.startFocus({ taskId })
      } catch {
        return
      }
    }
    router.push('/pomodoro')
  }

  return { startFocusFor }
}
