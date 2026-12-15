import { fileURLToPath } from 'node:url'
import { dirname, resolve } from 'node:path'
import express from 'express'
import { createServer as createViteServer } from 'vite'

const __dirname = dirname(fileURLToPath(import.meta.url))
const root = resolve(__dirname, '..')
const isProd = process.env.NODE_ENV === 'production'
const dist = resolve(root, 'dist')

const app = express()

// 只代理 /api/ 下的请求。若写成 '/api'，以 /api 开头的页面路由（例如 /api-keys）
// 也会被当作接口转发到后端并返回 404。
app.use('/api/', createProxyMiddleware({
  target: process.env.ONEAI_API_URL || 'http://localhost:8080'
}))

if (isProd) {
  // 生产：静态资源 + SPA history 兜底
  app.use(express.static(dist, { index: false }))
  app.use((req, res, next) => {
    if (req.method !== 'GET' && req.method !== 'HEAD') {
      return next()
    }
    res.sendFile(resolve(dist, 'index.html'))
  })
} else {
  // 开发：Vite 中间件，appType=spa 自带 history 兜底与 HMR
  const vite = await createViteServer({
    root,
    server: { middlewareMode: true },
    appType: 'spa'
  })
  app.use(vite.middlewares)
}

const port = Number(process.env.PORT || 5173)
app.listen(port, () => {
  console.log(`oneAI web server listening on http://localhost:${port}`)
})

/** 简易反向代理，把 /api 转发到 Java 后端。 */
function createProxyMiddleware(options) {
  // 逐跳首部不能转发；content-length 由 fetch 依据实际 body 重新计算。
  // expect 是 HTTP/1.1 特有，Node fetch(undici) 不支持，必须剔除。
  const HOP_BY_HOP = new Set([
    'connection', 'keep-alive', 'transfer-encoding', 'upgrade',
    'proxy-authenticate', 'proxy-authorization', 'te', 'trailer',
    'content-length', 'content-encoding', 'host', 'expect'
  ])

  return async (req, res, next) => {
    // req.originalUrl 保留完整的 /api/v1/... 路径，后端路由本身就以 /api/v1 开头，无需剥前缀。
    const targetUrl = new URL(req.originalUrl, options.target)
    try {
      const chunks = []
      for await (const chunk of req) {
        chunks.push(Buffer.from(chunk))
      }
      const body = chunks.length ? Buffer.concat(chunks) : undefined

      const headers = {}
      for (const [key, value] of Object.entries(req.headers)) {
        if (!HOP_BY_HOP.has(key.toLowerCase()) && value !== undefined) {
          headers[key] = value
        }
      }
      headers.host = targetUrl.host

      const upstream = await fetch(targetUrl, {
        method: req.method,
        headers,
        body: ['GET', 'HEAD'].includes(req.method) ? undefined : body
      })
      res.status(upstream.status)
      upstream.headers.forEach((value, key) => {
        if (!HOP_BY_HOP.has(key.toLowerCase())) {
          res.setHeader(key, value)
        }
      })
      res.end(Buffer.from(await upstream.arrayBuffer()))
    } catch (error) {
      console.error('[proxy] request failed:', req.method, req.originalUrl, error.message, error.cause?.message)
      next(error)
    }
  }
}
