/**
 * 回归测试：反向代理必须逐块透传 SSE。
 *
 * 曾经的实现用 `res.end(Buffer.from(await upstream.arrayBuffer()))`，
 * 把整个响应缓冲到结束才吐出，模型流式回复会退化成「等很久，然后整段出现」。
 * 本测试起一个逐块推送的上游服务，断言代理下游能分批收到内容。
 */
import { createServer } from 'node:http'
import { once } from 'node:events'
import express from 'express'
import { createProxyMiddleware } from '../server/proxy.js'

const CHUNK_INTERVAL_MS = 150
const CHUNK_COUNT = 3

function startUpstream() {
  const server = createServer(async (req, res) => {
    res.writeHead(200, {
      'Content-Type': 'text/event-stream',
      'Cache-Control': 'no-cache',
      Connection: 'keep-alive'
    })
    for (let index = 0; index < CHUNK_COUNT; index += 1) {
      res.write(`data: chunk-${index}\n\n`)
      await new Promise((resolve) => setTimeout(resolve, CHUNK_INTERVAL_MS))
    }
    res.end()
  })
  server.listen(0, '127.0.0.1')
  return once(server, 'listening').then(() => server)
}

function startProxy(target) {
  const app = express()
  app.use('/api/', createProxyMiddleware({ target }))
  const server = app.listen(0, '127.0.0.1')
  return once(server, 'listening').then(() => server)
}

const upstream = await startUpstream()
const upstreamPort = upstream.address().port
const proxy = await startProxy(`http://127.0.0.1:${upstreamPort}`)
const proxyPort = proxy.address().port

const arrivals = []
const began = Date.now()

const response = await fetch(`http://127.0.0.1:${proxyPort}/api/v1/chat/stream`, {
  headers: { Accept: 'text/event-stream' }
})

const reader = response.body.getReader()
for (;;) {
  const { done, value } = await reader.read()
  if (done) break
  if (value && value.length) {
    arrivals.push({ at: Date.now() - began, size: value.length })
  }
}

upstream.close()
proxy.close()

if (arrivals.length < 2) {
  console.error(`FAIL: 期望分块到达，实际只收到 ${arrivals.length} 块（整体缓冲）`)
  process.exit(1)
}

const spread = arrivals[arrivals.length - 1].at - arrivals[0].at
if (spread <= CHUNK_INTERVAL_MS) {
  console.error(`FAIL: 期望内容分批到达，实际间隔 ${spread}ms（疑似整体缓冲）`)
  process.exit(1)
}

console.log(
  `PASS: SSE 分块到达于 ${arrivals.map((item) => `${item.at}ms`).join(', ')}`
)
