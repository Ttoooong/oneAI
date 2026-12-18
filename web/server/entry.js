import { fileURLToPath } from 'node:url'
import { dirname, resolve } from 'node:path'
import { readFile } from 'node:fs/promises'
import express from 'express'
import { createServer as createViteServer } from 'vite'
import { createProxyMiddleware } from './proxy.js'

const __dirname = dirname(fileURLToPath(import.meta.url))
const root = resolve(__dirname, '..')
const isProd = process.env.NODE_ENV === 'production'

const app = express()
const vite = isProd
  ? null
  : await createViteServer({
      root,
      server: { middlewareMode: true },
      appType: 'custom'
    })

// 只代理 /api/ 下的请求。若写成 '/api'，以 /api 开头的页面路由（例如 /api-keys）
// 也会被当作接口转发到后端并返回 404。
app.use('/api/', createProxyMiddleware({
  target: process.env.ONEAI_API_URL || 'http://localhost:8080'
}))

// 静态资源与 Vite 模块请求必须先于 SSR 兜底处理，
// 否则 /src/*.ts、/assets/*.js 会被当成页面返回 HTML，浏览器无法执行脚本。
if (isProd) {
  app.use(express.static(resolve(root, 'dist/client'), { index: false }))
} else {
  app.use(vite.middlewares)
}

app.use('*', async (req, res, next) => {
  if (req.method !== 'GET' && req.method !== 'HEAD') {
    return next()
  }
  const url = req.originalUrl
  try {
    let template
    let renderResult

    if (vite) {
      template = await vite.transformIndexHtml(url, await readFile(resolve(root, 'index.html'), 'utf-8'))
      const entry = await vite.ssrLoadModule('/server/entry-server.ts')
      renderResult = await entry.render(url)
    } else {
      template = await readFile(resolve(root, 'dist/client/client.html'), 'utf-8')
      const entry = await import(resolve(root, 'dist/server/entry-server.js'))
      renderResult = await entry.render(url)
    }

    const state = JSON.stringify({ user: null }).replace(/</g, '\\u003c')

    const html = template
      .replace('<!--app-html-->', renderResult.html)
      .replace('<!--initial-state-->', state)

    res.status(200).set({ 'Content-Type': 'text/html' }).end(html)
  } catch (error) {
    if (vite) {
      vite.ssrFixStacktrace(error)
    }
    next(error)
  }
})

const port = Number(process.env.PORT || 5173)
app.listen(port, () => {
  console.log(`oneAI web server listening on http://localhost:${port}`)
})
