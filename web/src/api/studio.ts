/**
 * 编排平台 API：应用、工作流、MCP、技能、工作台概览。
 */

import { del, get, post, put } from './client'
import type {
  AggregateMcpTool,
  McpServer,
  Portal,
  QuotaPolicy,
  Skill,
  SkillParam,
  SkillVersion,
  StudioApp,
  StudioOverview,
  WorkflowRun
} from './types'

export const studioApi = {
  overview: () => get<StudioOverview>('/studio/overview'),
  /** 门户：已发布应用列表，终端用户从这里进入对话。 */
  portal: () => get<Portal>('/studio/portal'),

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
  mcpHealth: () => post<McpServer[]>('/studio/mcp/health'),
  aggregateMcpTools: () => get<AggregateMcpTool[]>('/studio/mcp/aggregate/tools'),

  quotas: () => get<QuotaPolicy[]>('/studio/quotas'),
  createQuota: (body: { scope: string; target: string; limitPerMinute: number; enabled?: boolean }) =>
    post<QuotaPolicy>('/studio/quotas', body),
  deleteQuota: (policyId: string) => del<void>(`/studio/quotas/${policyId}`),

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
  publishSkill: (skillId: string, changelog?: string) =>
    post<SkillVersion>(`/studio/skills/${skillId}/publish`, { changelog }),
  skillVersions: (skillId: string) => get<SkillVersion[]>(`/studio/skills/${skillId}/versions`),
  runSkill: (skillId: string, input: string) =>
    post<{ output: string; promptTokens: number; completionTokens: number }>(
      `/studio/skills/${skillId}/run`,
      { input }
    )
}
