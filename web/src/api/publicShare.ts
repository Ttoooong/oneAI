/**
 * 公开分享接口：分享页不需要登录态，所以不经过带 JWT 的通用客户端。
 */

import type { PublicShare } from './types'

async function read<T>(response: Response): Promise<T> {
  const payload = await response.json().catch(() => null)
  if (!response.ok || payload?.success === false) {
    throw new Error(payload?.error?.message || `请求失败（${response.status}）`)
  }
  return payload.data as T
}

export async function fetchPublicShare(token: string): Promise<PublicShare> {
  const response = await fetch(`/api/v1/public/shares/${token}`)
  return read<PublicShare>(response)
}

export async function verifySharePassword(token: string, password: string): Promise<PublicShare> {
  const response = await fetch(`/api/v1/public/shares/${token}/verify`, {
    method: 'POST',
    headers: password ? { 'X-Share-Password': password } : {}
  })
  return read<PublicShare>(response)
}

export async function submitShareFeedback(
  token: string,
  password: string,
  logId: string,
  value: number
): Promise<void> {
  const headers: Record<string, string> = { 'Content-Type': 'application/json' }
  if (password) {
    headers['X-Share-Password'] = password
  }
  const response = await fetch(`/api/v1/public/shares/${token}/logs/${logId}/feedback`, {
    method: 'POST',
    headers,
    body: JSON.stringify({ value })
  })
  await read(response)
}
