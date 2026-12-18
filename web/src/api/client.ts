/**
 * 后端 API 客户端。
 *
 * <p>统一处理 oneAI 的响应包装（requestId/success/data/error），失败时抛出带类型信息的错误，
 * 供页面做差异化提示。所有请求带 JWT。
 */

export interface ApiErrorBody {
  type: string
  message: string
  details?: { field: string; message: string }[]
}

export class ApiRequestError extends Error {
  readonly status: number
  readonly type: string
  readonly details: { field: string; message: string }[]

  constructor(status: number, body: ApiErrorBody) {
    super(body?.message || '请求失败')
    this.name = 'ApiRequestError'
    this.status = status
    this.type = body?.type || 'UNKNOWN'
    this.details = body?.details || []
  }
}

const TOKEN_KEY = 'oneai.token'

export function getToken(): string | null {
  if (typeof window === 'undefined') {
    return null
  }
  try {
    return window.localStorage.getItem(TOKEN_KEY)
  } catch {
    return null
  }
}

export function setToken(token: string | null) {
  if (typeof window === 'undefined') {
    return
  }
  try {
    if (token) {
      window.localStorage.setItem(TOKEN_KEY, token)
    } else {
      window.localStorage.removeItem(TOKEN_KEY)
    }
  } catch {
    // 隐私模式下 localStorage 不可用，忽略
  }
}

interface RequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'DELETE'
  body?: unknown
  raw?: boolean
  signal?: AbortSignal
}

/** 开发期与生产期共用：走同源 /api，由 web/server/entry.js 反向代理到 Java 后端。 */
export function apiBaseUrl(): string {
  return '/api/v1'
}

export async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const headers: Record<string, string> = {}
  if (options.body !== undefined) {
    headers['Content-Type'] = 'application/json'
  }
  const token = getToken()
  if (token) {
    headers['Authorization'] = `Bearer ${token}`
  }

  const response = await fetch(`${apiBaseUrl()}${path}`, {
    method: options.method || 'GET',
    headers,
    body: options.body === undefined ? undefined : JSON.stringify(options.body),
    signal: options.signal
  })

  if (response.status === 401) {
    setToken(null)
    throw new ApiRequestError(401, { type: 'UNAUTHORIZED', message: '登录已过期，请重新登录' })
  }

  const payload = await response.json().catch(() => null)
  if (!response.ok || payload?.success === false) {
    throw new ApiRequestError(response.status, payload?.error || { type: 'UNKNOWN', message: '请求失败' })
  }
  return payload?.data as T
}

export function get<T>(path: string, options?: Omit<RequestOptions, 'method' | 'body'>) {
  return request<T>(path, { ...options, method: 'GET' })
}

export function post<T>(path: string, body?: unknown, options?: Omit<RequestOptions, 'method' | 'body'>) {
  return request<T>(path, { ...options, method: 'POST', body })
}

export function del<T>(path: string, options?: Omit<RequestOptions, 'method' | 'body'>) {
  return request<T>(path, { ...options, method: 'DELETE' })
}

export function put<T>(path: string, body?: unknown, options?: Omit<RequestOptions, 'method' | 'body'>) {
  return request<T>(path, { ...options, method: 'PUT', body })
}

/** 上传文件：走 multipart，返回已上传文件的元信息。 */
export async function uploadFile(file: File): Promise<UploadedFile> {
  const form = new FormData()
  form.append('file', file)
  const headers: Record<string, string> = {}
  const token = getToken()
  if (token) {
    headers['Authorization'] = `Bearer ${token}`
  }
  const response = await fetch(`${apiBaseUrl()}/files`, {
    method: 'POST',
    headers,
    body: form
  })
  const payload = await response.json().catch(() => null)
  if (!response.ok || payload?.success === false) {
    throw new ApiRequestError(response.status, payload?.error || { type: 'UNKNOWN', message: '上传失败' })
  }
  return payload.data as UploadedFile
}

export interface UploadedFile {
  fileId: string
  filename: string
  size: number
  contentType: string
  createdAt: string
}
