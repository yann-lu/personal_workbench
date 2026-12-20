import { createApp } from 'vue'
import { createPinia } from 'pinia'
import '@fontsource/manrope/400.css'
import '@fontsource/manrope/500.css'
import '@fontsource/manrope/600.css'
import '@fontsource/manrope/700.css'
import '@fontsource/manrope/800.css'
import '@fontsource/noto-sans-sc/400.css'
import '@fontsource/noto-sans-sc/500.css'
import '@fontsource/noto-sans-sc/700.css'
import '@fontsource/jetbrains-mono/400.css'
import '@fontsource/jetbrains-mono/500.css'
import 'highlight.js/styles/github.css'
import '@/styles/global.css'

import App from './App.vue'
import { router } from './router'
import { bindHttpHandlers } from '@/shared/lib/http'
import { useToastStore } from '@/shared/ui/toast-store'

const app = createApp(App)
const pinia = createPinia()
app.use(pinia)

const toastStore = useToastStore(pinia)
bindHttpHandlers({
  onError: (message) => toastStore.error(message),
  onUnauthorized: () => {
    toastStore.error('登录已失效，请重新登录')
    window.setTimeout(() => {
      if (router.currentRoute.value.path !== '/login') {
        router.replace({ path: '/login', query: { redirect: router.currentRoute.value.fullPath } })
      }
    }, 400)
  },
})

app.use(router)

app.mount('#app')
