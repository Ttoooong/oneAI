import { createServer } from 'node:http'
import assert from 'node:assert/strict'
import { createProxyMiddleware } from '../server/proxy.js'

/**
 * 反向代理的流式回归测试。
 *
 * <p>曾经的实现用 arrayBuffer() 读满整个上游响应再一次性写出，
 * 导致 SSE 流式对话退化成「等模型生成完才整段显示」。
 * 这里断言事件必须在流式过程中陆续到达。
 */
const upstream = createServer((req, res) => {
  res.writeHead(200, { 'Content-Type': 'text/event-stream;charset=UTF-8' })
  let n = 0
  const timer = setInterval(() => {
    n += 1
    res.write(`data: {"delta":"chunk-${n}"}\n\n`)
    if (n >= 3) {
      clearInterval(timer)
      res.write('data: [DONE]\n\n')
      res.end()
    }
  }, 150)
})
await new Promise((resolve) => upstream.listen(0, resolve))

const handler = createProxyMiddleware({ target: `http://127.0.0.1:${upstream.address().port}` })
const server = createServer((req, res) => {
  // Express 的 res.status / res.setHeader 语义
  res.status = (code) => { res.statusCode = code; return res }
  handler(req, res, (err) => { res.statusCode = 500; res.end(String(err)) })
})
await new Promise((resolve) => server.listen(0, resolve))

const arrivals = []
const started = Date.now()
const response = await fetch(`http://127.0.0.1:${server.address().port}/api/v1/test/stream`)
assert.equal(response.headers.get('content-type'), 'text/event-stream;charset=UTF-8')
const reader = response.body.getReader()
for (;;) {
  const { done, value } = await reader.read()
  if (done) break
  arrivals.push(Date.now() - started)
}
server.close()
upstream.close()

assert.ok(arrivals.length >= 2, `期望事件分块到达，实际收到 ${arrivals.length} 块`)
assert.ok(
  arrivals[arrivals.length - 1] - arrivals[0] > 100,
  `期望事件在流式过程中陆续到达，实际时刻 ${arrivals.join(', ')}`
)
console.log(`PASS: SSE 分块到达于 ${arrivals.join('ms, ')}ms`)
