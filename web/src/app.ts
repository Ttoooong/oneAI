import { createSSRApp } from 'vue'
import { createPinia } from 'pinia'
import App from './App.vue'
import { createAppRouter, setupRouterGuards } from './router'
import { useUiStore } from './stores/ui'

export function createApp() {
  const app = createSSRApp(App)
  const router = createAppRouter()
  setupRouterGuards(router)
  const pinia = createPinia()
  app.use(pinia)
  app.use(router)
  // 主题与语言在应用启动时应用，避免登录页等非控制台页面丢失偏好
  useUiStore(pinia).init()
  return { app, router }
}
