/**
 * 应用控制台 API：CHAT 应用对话、对话日志反馈、工作流触发器、插件市场。
 */

import { del, get, post, put } from './client'
import type { ChatLog, Plugin, PluginParam, StudioApp, WorkflowRun, WorkflowTrigger } from './types'

export const appApi = {
  list: (type = 'CHAT') => get<StudioApp[]>(`/studio/apps?type=${encodeURIComponent(type)}`),
  get: (appId: string) => get<StudioApp>(`/studio/apps/${appId}`),
  create: (body: {
    name: string
    type: string
    description?: string
    icon?: string
    config?: Record<string, unknown>
  }) => post<StudioApp>('/studio/apps', body),
  update: (
    appId: string,
    body: {
      name?: string
      description?: string
      icon?: string
      published?: boolean
      config?: Record<string, unknown>
    }
  ) => put<StudioApp>(`/studio/apps/${appId}`, body),
  remove: (appId: string) => del<void>(`/studio/apps/${appId}`),

  logs: (appId: string) => get<ChatLog[]>(`/studio/apps/${appId}/logs`),
  feedback: (logId: string, feedback: 'GOOD' | 'BAD' | 'NONE', comment?: string) =>
    post<ChatLog>(`/studio/logs/${logId}/feedback`, { feedback, comment }),

  triggers: (appId: string) => get<WorkflowTrigger[]>(`/studio/apps/${appId}/triggers`),
  createTrigger: (appId: string, body: { type: string; cron?: string; input?: string; enabled?: boolean }) =>
    post<WorkflowTrigger>(`/studio/apps/${appId}/triggers`, body),
  toggleTrigger: (triggerId: string, enabled: boolean) =>
    post<WorkflowTrigger>(`/studio/triggers/${triggerId}/enabled?enabled=${enabled}`),
  deleteTrigger: (triggerId: string) => del<void>(`/studio/triggers/${triggerId}`),
  replayRun: (appId: string, runId: string, fromNodeId?: string) =>
    post<WorkflowRun>(`/studio/apps/${appId}/runs/${runId}/replay`, { fromNodeId })
}

export const pluginApi = {
  list: () => get<Plugin[]>('/studio/plugins'),
  create: (body: {
    name: string
    description?: string
    method?: string
    url: string
    headers?: Record<string, string>
    bodyTemplate?: string
    params?: PluginParam[]
    enabled?: boolean
  }) => post<Plugin>('/studio/plugins', body),
  update: (pluginId: string, body: Partial<Plugin>) => put<Plugin>(`/studio/plugins/${pluginId}`, body),
  remove: (pluginId: string) => del<void>(`/studio/plugins/${pluginId}`),
  importOpenApi: (spec: string) =>
    post<{ imported: number; plugins: Plugin[] }>('/studio/plugins/import', { spec }),
  invoke: (pluginId: string, args: Record<string, unknown>) =>
    post<{ output: string; status: number }>(`/studio/plugins/${pluginId}/invoke`, { arguments: args })
}
