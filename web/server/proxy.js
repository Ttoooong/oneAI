/**
 * 反向代理：把 /api 转发到 Java 后端。
 *
 * 关键点是流式透传。SSE（模型流式回复）必须逐块立刻下发给浏览器，
 * 若像普通代理那样 `res.end(Buffer.from(await upstream.arrayBuffer()))`，
 * 整个响应会被一次性缓冲到结束才吐出，前端的打字机效果会退化成
 * 「等很久，然后整段出现」。
 */

/** 逐跳首部不能转发；content-length 由 fetch 依据实际 body 重新计算。 */
/** expect 是 HTTP/1.1 特有，Node fetch(undici) 不支持，必须剔除。 */
const HOP_BY_HOP = new Set([
  'connection', 'keep-alive', 'transfer-encoding', 'upgrade',
  'proxy-authenticate', 'proxy-authorization', 'te', 'trailer',
  'content-length', 'content-encoding', 'host', 'expect'
])

/**
 * @param {{ target: string }} options
 * @returns {import('express').RequestHandler}
 */
export function createProxyMiddleware(options) {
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
        body: ['GET', 'HEAD'].includes(req.method) ? undefined : body,
        // 客户端断开时立刻中止上游请求，避免后端继续生成无人接收的响应。
        signal: req.signal
      })
      res.status(upstream.status)
      upstream.headers.forEach((value, key) => {
        if (!HOP_BY_HOP.has(key.toLowerCase())) {
          res.setHeader(key, value)
        }
      })

      if (!upstream.body) {
        res.end()
        return
      }

      // 逐块下推：不等响应结束，浏览器能立刻收到第一段内容。
      const reader = upstream.body.getReader()
      try {
        for (;;) {
          const { done, value } = await reader.read()
          if (done) break
          if (value && value.length) {
            res.write(Buffer.from(value))
          }
        }
      } catch (error) {
        // 上游中途断开：响应头已经发出，无法再走 next(error)，
        // 只能把当前响应收尾，避免连接悬挂。
        if (!res.headersSent) {
          next(error)
          return
        }
        res.end()
        return
      }
      res.end()
    } catch (error) {
      if (error?.name === 'AbortError') {
        // 客户端已断开，属于正常收尾。
        res.end()
        return
      }
      console.error('[proxy] request failed:', req.method, req.originalUrl, error.message, error?.cause?.message)
      next(error)
    }
  }
}
