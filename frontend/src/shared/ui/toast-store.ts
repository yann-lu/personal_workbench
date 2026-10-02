import { defineStore } from 'pinia'
import { ref } from 'vue'

export type ToastKind = 'info' | 'success' | 'error'

export interface Toast {
  id: number
  kind: ToastKind
  message: string
  actionLabel?: string
  action?: () => void
}

let seq = 0

export const useToastStore = defineStore('toast', () => {
  const toasts = ref<Toast[]>([])

  function dismiss(id: number) {
    toasts.value = toasts.value.filter((t) => t.id !== id)
  }

  function push(toast: Omit<Toast, 'id'>, duration = 3600): number {
    const id = ++seq
    toasts.value.push({ ...toast, id })
    window.setTimeout(() => dismiss(id), duration)
    return id
  }

  function info(message: string) {
    return push({ kind: 'info', message })
  }
  function success(message: string, actionLabel?: string, action?: () => void) {
    return push({ kind: 'success', message, actionLabel, action })
  }
  function error(message: string) {
    return push({ kind: 'error', message }, 5200)
  }

  return { toasts, push, dismiss, info, success, error }
})
