import { defineStore } from 'pinia'
import { ref } from 'vue'
import { getData, postData } from '@/shared/lib/http'
import { clearToken, setToken } from '@/shared/lib/http'
import type { ID } from '@/shared/types'

export interface UserProfile {
  id: ID
  username: string
  nickname: string | null
}

export const useSessionStore = defineStore('session', () => {
  const user = ref<UserProfile | null>(null)
  const loggingIn = ref(false)

  async function login(username: string, password: string): Promise<void> {
    loggingIn.value = true
    try {
      const data = await postData<{ token: string }>('/api/auth/login', { username, password })
      setToken(data.token)
      await fetchMe()
    } finally {
      loggingIn.value = false
    }
  }

  async function fetchMe(): Promise<void> {
    user.value = await getData<UserProfile>('/api/auth/me')
  }

  function logout(): void {
    user.value = null
    clearToken()
  }

  return { user, loggingIn, login, fetchMe, logout }
})
