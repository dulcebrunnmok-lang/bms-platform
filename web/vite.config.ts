import { fileURLToPath, URL } from 'node:url'

import vue from '@vitejs/plugin-vue'
import { defineConfig } from 'vitest/config'

export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  build: {
    // 产物目录改名，避免与前端路由 /assets 冲突（nginx 会把它当成静态目录）
    assetsDir: 'static',
  },
  server: {
    port: 5173,
    // 开发期把 /api 与 /ws 代理到平台核心服务
    proxy: {
      '/api': 'http://localhost:8080',
      '/ws': { target: 'ws://localhost:8080', ws: true },
    },
  },
  test: {
    environment: 'jsdom',
    globals: true,
  },
})
