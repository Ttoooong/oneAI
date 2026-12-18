import { fileURLToPath, URL } from 'node:url'
import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig(() => ({
  plugins: [vue()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url))
    }
  },
  build: {
    outDir: 'dist/client',
    rollupOptions: {
      // 控制台是纯 SPA：客户端产物只有一份 HTML 入口。
      input: 'index.html'
    }
  },
  server: {
    port: 5173
    // 不再在这里配置 proxy：web/server/entry.js 已用 Express 自行转发 /api/，
    // Vite 的 proxy 在 middleware 模式下同样会生效，且按前缀匹配会把 /api-keys 这类页面路由也转发到后端。
  }
}))
