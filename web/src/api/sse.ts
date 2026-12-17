/**
 * SSE 客户端：解析 oneAI 的流式事件。
 *
 * <p>后端事件格式为 `event: <name>\ndata: <payload>\n\n`，其中 citations 为 JSON，
 * delta 为纯文本增量。
 */

export interface AgentTraceStep {
  seq: number
  type: string
  name?: string
  arguments?: string | null
  result?: string | null
  ok?: boolean
  latencyMs?: number
  thought?: string | null
}

export interface StreamHandlers {
  onCitations?: (citations: unknown[]) => void
  /** 本体依据：本次回答用到的实体与关系事实。 */
  onOntology?: (evidence: OntologyEvidence[]) => void
  onStep?: (step: AgentTraceStep) => void
  onToolCall?: (step: AgentTraceStep) => void
  onToolResult?: (step: AgentTraceStep) => void
  onDelta?: (text: string) => void
  onDone?: (data?: Record<string, unknown>) => void
  onError?: (message: string) => void
}

export interface OntologyEvidence {
  spaceId: string
  traceId?: string | null
  seedTitles: string[]
  facts: string[]
}

/**
 * 用 fetch + ReadableStream 实现 SSE。
 *
 * <p>选 fetch 而非 EventSource 的原因：需要带 Authorization 头，且 POST 请求不被 EventSource 支持。
 */
export async function streamChat(
  url: string,
  body: unknown,
  token: string | null,
  handlers: StreamHandlers,
  signal?: AbortSignal
): Promise<void> {
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
    Accept: 'text/event-stream'
  }
  if (token) {
    headers['Authorization'] = `Bearer ${token}`
  }

  const response = await fetch(url, {
    method: 'POST',
    headers,
    body: JSON.stringify(body),
    signal
  })

  if (!response.ok || !response.body) {
    let message = `请求失败（${response.status}）`
    try {
      const payload = await response.json()
      message = payload?.error?.message || message
    } catch {
      // 忽略，保留默认文案
    }
    handlers.onError?.(message)
    return
  }

  const reader = response.body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buffer = ''

  try {
    for (;;) {
      const { done, value } = await reader.read()
      if (done) {
        break
      }
      buffer += decoder.decode(value, { stream: true })

      let boundary = buffer.indexOf('\n\n')
      while (boundary !== -1) {
        const frame = buffer.slice(0, boundary)
        buffer = buffer.slice(boundary + 2)
        handleFrame(frame, handlers)
        boundary = buffer.indexOf('\n\n')
      }
    }
    if (buffer.trim()) {
      handleFrame(buffer, handlers)
    }
    handlers.onDone?.()
  } catch (error) {
    if ((error as Error)?.name === 'AbortError') {
      return
    }
    handlers.onError?.((error as Error)?.message || '流式响应中断')
  }
}

function handleFrame(frame: string, handlers: StreamHandlers) {
  let event = 'message'
  const dataLines: string[] = []

  for (const line of frame.split('\n')) {
    if (line.startsWith('event:')) {
      event = line.slice(6).trim()
    } else if (line.startsWith('data:')) {
      dataLines.push(line.slice(5).replace(/^ /, ''))
    }
  }
  if (dataLines.length === 0) {
    return
  }
  const payload = dataLines.join('\n')

  switch (event) {
    case 'citations':
      try {
        const parsed = JSON.parse(payload)
        handlers.onCitations?.(Array.isArray(parsed) ? parsed : [])
      } catch {
        handlers.onCitations?.([])
      }
      break
    case 'ontology':
      try {
        const parsed = JSON.parse(payload)
        handlers.onOntology?.(Array.isArray(parsed) ? parsed : [])
      } catch {
        // 依据解析失败不影响回答展示
      }
      break
    case 'delta':
      handlers.onDelta?.(payload)
      break
    case 'step':
    case 'tool_call':
    case 'tool_result':
      try {
        const parsed = JSON.parse(payload) as AgentTraceStep
        if (event === 'step') {
          handlers.onStep?.(parsed)
        } else if (event === 'tool_call') {
          handlers.onToolCall?.(parsed)
        } else {
          handlers.onToolResult?.(parsed)
        }
      } catch {
        // 轨迹事件解析失败不应打断主回答
      }
      break
    case 'error':
      try {
        const parsed = JSON.parse(payload)
        handlers.onError?.(parsed?.error?.message || '生成回答失败')
      } catch {
        handlers.onError?.('生成回答失败')
      }
      break
    case 'done':
      try {
        const parsed = JSON.parse(payload)
        handlers.onDone?.(parsed && typeof parsed === 'object' ? parsed : {})
      } catch {
        handlers.onDone?.({})
      }
      break
    default:
      break
  }
}
