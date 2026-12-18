/**
 * 反向代理：把 /api 转发到 Java 后端。
 *
 * <p>按块透传上游响应，SSE 流式对话才能实时到达浏览器；
 * 若先把响应整体读入内存再一次性写出，流式会退化成「等全部生成完才显示」。
 */
export function createProxyMiddleware(options) {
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

      // 把客户端断开传递给上游：否则浏览器关掉页面后，后端的 SSE 任务与上游调用仍在空转。
      const upstream = await fetch(targetUrl, {
        method: req.method,
        headers,
        body: ['GET', 'HEAD'].includes(req.method) ? undefined : body,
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
        // 上游中断时把已收到的部分如实结束，不要再抛给上层造成 500。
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
        // 客户端主动断开，无需报错。
        res.end()
        return
      }
      console.error('[proxy] request failed:', req.method, req.originalUrl, error.message, error.cause?.message)
      next(error)
    }
  }
}
