import { createSSRApp } from 'vue'
import { createPinia } from 'pinia'
import App from './App.vue'
import { createAppRouter, setupRouterGuards } from './router'

export function createApp() {
  const app = createSSRApp(App)
  const router = createAppRouter()
  setupRouterGuards(router)
  app.use(router)
  app.use(createPinia())
  return { app, router }
}
