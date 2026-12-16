import { createApp } from './app'

/**
 * 应用入口：创建应用并挂载。控制台为纯 SPA，无服务端渲染。
 */
const { app, router } = createApp()

router.isReady().then(() => {
  app.mount('#app')
})
