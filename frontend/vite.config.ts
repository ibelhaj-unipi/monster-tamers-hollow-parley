/// <reference types="vitest/config" />
import { fileURLToPath, URL } from 'node:url'
import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

// The dev server only serves the Vue app. It never proxies the backend:
// every API call goes straight from the browser to the HTTPS Gateway (TR-05).
export default defineConfig(({ mode }) => ({
  plugins: [vue()],
  // The mock Gateway's service worker is only served in `--mode mock`.
  publicDir: mode === 'mock' ? 'mock-public' : 'public',
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    port: 5173,
    strictPort: true,
  },
  test: {
    environment: 'jsdom',
    globals: true,
    include: ['src/**/*.spec.ts'],
    restoreMocks: true,
  },
}))
