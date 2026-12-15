/**
 * 编排平台 API：应用、工作流、MCP、技能、工作台概览。
 */

import { del, get, post, put } from './client'
import type {
  AppShare,
  McpServer,
  Plugin,
  Skill,
  SkillParam,
  StudioApp,
  StudioOverview,
  InvokePluginResult,
  WorkflowDebugResult,
  WorkflowRun,
  WorkflowTrigger,
  WorkflowVersion
} from './types'

/** 控制台内对话应用的流式接口地址（SSE，需带 JWT）。 */
export function appCompletionUrl(appId: string) {
  return `/api/v1/studio/apps/${appId}/completions`
}

export const studioApi = {
  overview: () => get<StudioOverview>('/studio/overview'),

  feedback: (logId: string, value: number, note?: string) =>
    post<void>(`/chat/logs/${logId}/feedback`, { value, note }),

  apps: (type?: string) => get<StudioApp[]>(`/studio/apps${type ? `?type=${type}` : ''}`),
  app: (appId: string) => get<StudioApp>(`/studio/apps/${appId}`),
  createApp: (body: {
    name: string
    type: string
    description?: string
    icon?: string
    config?: Record<string, unknown>
  }) => post<StudioApp>('/studio/apps', body),
  updateApp: (
    appId: string,
    body: {
      name?: string
      description?: string
      icon?: string
      published?: boolean
      config?: Record<string, unknown>
    }
  ) => put<StudioApp>(`/studio/apps/${appId}`, body),
  deleteApp: (appId: string) => del<void>(`/studio/apps/${appId}`),

  runWorkflow: (appId: string, input: string) =>
    post<WorkflowRun>(`/studio/apps/${appId}/workflow/run`, { input }),
  runs: (appId: string) => get<WorkflowRun[]>(`/studio/apps/${appId}/runs`),
  replayRun: (appId: string, runId: string) =>
    post<WorkflowRun>(`/studio/apps/${appId}/runs/${runId}/replay`),
  triggers: (appId: string) => get<WorkflowTrigger[]>(`/studio/apps/${appId}/triggers`),
  createTrigger: (appId: string, body: {
    type: string
    name?: string
    intervalMinutes?: number
    input?: string
    enabled?: boolean
  }) => post<WorkflowTrigger>(`/studio/apps/${appId}/triggers`, body),
  updateTrigger: (appId: string, triggerId: string, body: {
    name?: string
    intervalMinutes?: number
    input?: string
    enabled?: boolean
  }) => put<WorkflowTrigger>(`/studio/apps/${appId}/triggers/${triggerId}`, body),
  deleteTrigger: (appId: string, triggerId: string) =>
    del<void>(`/studio/apps/${appId}/triggers/${triggerId}`),
  runTrigger: (appId: string, triggerId: string, input?: string) =>
    post<WorkflowRun>(`/studio/apps/${appId}/triggers/${triggerId}/run`, { input }),
  debugNode: (appId: string, nodeId: string, input: string) =>
    post<WorkflowDebugResult>(`/studio/apps/${appId}/workflow/debug`, { nodeId, input }),
  versions: (appId: string) => get<WorkflowVersion[]>(`/studio/apps/${appId}/versions`),
  publishVersion: (appId: string, note: string) =>
    post<WorkflowVersion>(`/studio/apps/${appId}/versions`, { note }),
  restoreVersion: (appId: string, versionId: string) =>
    post<StudioApp>(`/studio/apps/${appId}/versions/${versionId}/restore`),

  shares: (appId: string) => get<AppShare[]>(`/studio/apps/${appId}/shares`),
  createShare: (appId: string, body: { name?: string; password?: string; expiresAt?: string }) =>
    post<AppShare>(`/studio/apps/${appId}/shares`, body),
  updateShare: (
    appId: string,
    shareId: string,
    body: { name?: string; password?: string; enabled?: boolean; expiresAt?: string }
  ) => put<AppShare>(`/studio/apps/${appId}/shares/${shareId}`, body),
  deleteShare: (appId: string, shareId: string) =>
    del<void>(`/studio/apps/${appId}/shares/${shareId}`),

  mcpServers: () => get<McpServer[]>('/studio/mcp/servers'),
  createMcpServer: (body: {
    name: string
    endpoint: string
    transport?: string
    headers?: Record<string, string>
    enabled?: boolean
  }) => post<McpServer>('/studio/mcp/servers', body),
  refreshMcpServer: (serverId: string) =>
    post<McpServer>(`/studio/mcp/servers/${serverId}/refresh`),
  toggleMcpServer: (serverId: string, enabled: boolean) =>
    post<McpServer>(`/studio/mcp/servers/${serverId}/enabled?enabled=${enabled}`),
  deleteMcpServer: (serverId: string) => del<void>(`/studio/mcp/servers/${serverId}`),
  callMcpTool: (serverId: string, toolName: string, args: Record<string, unknown>) =>
    post<{ content: string }>(`/studio/mcp/servers/${serverId}/tools/call`, {
      toolName,
      arguments: args
    }),

  skills: () => get<Skill[]>('/studio/skills'),
  createSkill: (body: {
    name: string
    description?: string
    category?: string
    prompt: string
    params?: SkillParam[]
    enabled?: boolean
  }) => post<Skill>('/studio/skills', body),
  updateSkill: (
    skillId: string,
    body: {
      name?: string
      description?: string
      category?: string
      prompt?: string
      params?: SkillParam[]
      enabled?: boolean
    }
  ) => put<Skill>(`/studio/skills/${skillId}`, body),
  deleteSkill: (skillId: string) => del<void>(`/studio/skills/${skillId}`),
  runSkill: (skillId: string, input: string) =>
    post<{ output: string; promptTokens: number; completionTokens: number }>(
      `/studio/skills/${skillId}/run`,
      { input }
    ),

  plugins: () => get<Plugin[]>('/studio/plugins'),
  createPlugin: (body: {
    name: string
    description?: string
    type?: string
    method: string
    url: string
    headers?: Record<string, string>
    schema?: string
    enabled?: boolean
  }) => post<Plugin>('/studio/plugins', body),
  updatePlugin: (pluginId: string, body: {
    name?: string
    description?: string
    method?: string
    url?: string
    headers?: Record<string, string>
    enabled?: boolean
  }) => put<Plugin>(`/studio/plugins/${pluginId}`, body),
  deletePlugin: (pluginId: string) => del<void>(`/studio/plugins/${pluginId}`),
  invokePlugin: (pluginId: string, args: Record<string, unknown>) =>
    post<InvokePluginResult>(`/studio/plugins/${pluginId}/invoke`, { arguments: args }),
  importOpenApi: (spec: string) =>
    post<{ imported: number; plugins: Plugin[] }>('/studio/plugins/import', { spec })
}
