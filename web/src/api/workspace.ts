/**
 * 工作空间与账号安全 API：切换空间、邀请、配额、指标、找回密码、OAuth。
 */

import { del, get, post, put } from './client'
import type { AuthView, Invite, InvitePreview, Metrics, Quota, Workspace } from './types'

export const workspaceApi = {
  workspaces: () => get<Workspace[]>('/tenant/workspaces'),
  switchTenant: (tenantId: string) => post<AuthView>(`/tenant/switch?tenantId=${encodeURIComponent(tenantId)}`),

  invites: () => get<Invite[]>('/tenant/invites'),
  createInvite: (body: { email?: string; role?: string; expireDays?: number }) =>
    post<Invite>('/tenant/invites', body),
  revokeInvite: (inviteId: string) => del<void>(`/tenant/invites/${inviteId}`),
  acceptInvite: (token: string) => post<AuthView>(`/tenant/invites/${token}/accept`),
  previewInvite: (token: string) => get<InvitePreview>(`/auth/invites/${token}`),

  quota: () => get<Quota>('/tenant/quota'),
  updateQuota: (body: { monthlyTokens?: number; monthlyRequests?: number; rpm?: number }) =>
    put<Quota>('/tenant/quota', body),
  metrics: () => get<Metrics>('/metrics/overview')
}

export const accountApi = {
  forgotPassword: (email: string) =>
    post<{ message: string }>('/auth/forgot-password', { email }),
  resetPassword: (token: string, password: string) =>
    post<{ message: string }>('/auth/reset-password', { token, password }),
  verifyEmail: (token: string) => post<{ message: string }>('/auth/verify-email', { token }),
  oauthProviders: () => get<string[]>('/auth/oauth/providers'),
  oauthAuthorizeUrl: (provider: string) =>
    get<{ url: string; state: string }>(`/auth/oauth/${provider}/authorize-url`),
  oauthCallback: (provider: string, code: string, state: string) =>
    post<AuthView>(`/auth/oauth/${provider}/callback`, { code, state })
}
