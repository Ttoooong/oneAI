import { createApp as createVueApp } from 'vue'
import { createPinia } from 'pinia'
import App from './App.vue'
import { createAppRouter, setupRouterGuards } from './router'
import { useUiStore } from './stores/ui'

/**
 * 应用装配。控制台是纯 SPA：不需要服务端渲染，
 * 这样也避免了 SSR 入口与路由 API 不一致导致的启动失败。
 */
export function createApp() {
  const app = createVueApp(App)
  const router = createAppRouter()
  setupRouterGuards(router)
  const pinia = createPinia()
  app.use(pinia)
  app.use(router)
  // 主题与语言在应用启动时应用，避免登录页等非控制台页面丢失偏好
  useUiStore(pinia).init()
  return { app, router }
}
