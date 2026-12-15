import { createApp as createVueApp } from 'vue'
import { createPinia } from 'pinia'
import App from './App.vue'
import { createAppRouter, setupRouterGuards } from './router'

/**
 * 应用装配。控制台是纯 SPA：不需要服务端渲染，
 * 这样也避免了 SSR 入口与路由 API 不一致导致的启动失败。
 */
export function createApp() {
  const app = createVueApp(App)
  const router = createAppRouter()
  setupRouterGuards(router)
  app.use(router)
  app.use(createPinia())
  return { app, router }
}
