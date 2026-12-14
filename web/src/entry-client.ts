import { createApp } from './app'

/**
 * 客户端入口：接管服务端渲染出的 HTML，并挂载应用。
 */
const { app, router } = createApp()

router.isReady().then(() => {
  app.mount('#app')
})
