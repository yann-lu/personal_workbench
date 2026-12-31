import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import tailwindcss from '@tailwindcss/vite'
import { fileURLToPath, URL } from 'node:url'

export default defineConfig({
  plugins: [vue(), tailwindcss()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    port: 5173,
    proxy: {
      '/api/steward': {
        target: process.env.STEWARD_DEV_TARGET || 'http://127.0.0.1:19444',
        changeOrigin: true,
      },
      '/api': {
        target: process.env.WORKBENCH_DEV_API_TARGET || 'http://localhost:8080',
        changeOrigin: true,
      },
      '/uploads': {
        target: process.env.WORKBENCH_DEV_API_TARGET || 'http://localhost:8080',
        changeOrigin: true,
      },
      '/__tracebot': {
        target: process.env.TRACEBOT_DEV_TARGET || 'http://127.0.0.1:8090',
        changeOrigin: true,
        rewrite: (path) => path.replace(/^\/__tracebot/, '') || '/',
      },
    },
  },
})
