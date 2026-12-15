/**
 * 领域类型定义，与 Java 端 contract 模块保持一致。
 */

export interface UserView {
  id: string
  email: string
  displayName: string
  role: string
}

export interface TenantView {
  id: string
  name: string
  slug: string
}

export interface AuthView {
  token: string
  user: UserView
  tenant: TenantView
}

export interface WorkspaceView {
  tenantId: string
  name: string
  slug: string
  role: string
}

export interface InviteLink {
  id: string
  email: string | null
  role: string
  token: string
  invitePath: string
  expiresAt: string | null
  usedAt: string | null
  createdAt: string
}

export interface InvitePreview {
  tenantName: string
  email: string | null
  role: string
  valid: boolean
  reason: string | null
  expiresAt: string | null
}

export interface KbSettings {
  chunkMode: string
  chunkSize: number
  delimiter: string
  overlap: number
  trainingMode: string
  searchMode: string
  topK: number
  similarity: number
  rerank: boolean
  queryExtension: boolean
}

export interface KbView {
  id: string
  name: string
  description: string | null
  type: string
  parentId: string | null
  documentCount: number
  chunkCount: number
  settings: KbSettings
  tags: string[]
  createdAt: string
  updatedAt: string
}

export interface DocumentView {
  id: string
  name: string
  status: string
  chunkCount: number
  sourceType: string | null
  fileId: string | null
  type: string
  folderId: string | null
  tags: string[]
  errorMessage: string | null
  createdAt: string
  updatedAt: string
}

export interface ChunkView {
  id: string
  documentId: string
  seq: number
  content: string
  question: string | null
  tokenCount: number
  enabled: boolean
  pageNo: number | null
  createdAt: string
}

export interface KbMember {
  id: string
  userId: string
  email: string
  displayName: string
  role: string
  createdAt: string
}

export interface SearchHit {
  chunkId: string
  documentId: string
  documentName: string
  content: string
  question: string | null
  score: number
  source: string
  pageNo: number | null
}

export interface SearchResponse {
  hits: SearchHit[]
  mode: string
  durationMs: number
}

export interface ChatSession {
  id: string
  title: string | null
  createdAt: string
  updatedAt: string
}

export interface ChatMessage {
  id: string
  role: string
  content: string
  createdAt: string
}

export interface Citation {
  chunkId: string
  documentId: string
  documentName: string
  snippet: string
  score: number
  pageNo: number | null
}

/** 网页数据源：按周期抓取并在内容变化时增量重建。 */
export interface WebSource {
  id: string
  kbId: string
  url: string
  name: string | null
  intervalMinutes: number
  documentId: string | null
  lastStatus: string | null
  lastError: string | null
  lastSyncAt: string | null
  enabled: boolean
  createdAt: string
}

/** 标注纠错记录。 */
export interface KbAnnotation {
  id: string
  kbId: string
  documentId: string
  chunkId: string
  question: string | null
  correction: string
  note: string | null
  status: string
  createdBy: string | null
  createdAt: string
  appliedAt: string | null
}

export interface ApiKeyView {
  id: string
  name: string
  prefix: string
  scopes: string[]
  expiresAt: string | null
  enabled: boolean
  createdAt: string
  lastUsedAt: string | null
}

export interface CreatedApiKey {
  id: string
  name: string
  prefix: string
  plainKey: string
  scopes: string[]
  expiresAt: string | null
  createdAt: string
}

export interface UsageSummary {
  promptTokens: number
  completionTokens: number
  totalTokens: number
  requestCount: number
  since: string
}

export interface UsageItem {
  id: string
  kind: string
  model: string
  promptTokens: number
  completionTokens: number
  createdAt: string
}

export interface UsageResponse {
  summary: UsageSummary
  items: UsageItem[]
}

/** 编排平台：应用、工作流、Agent、MCP、技能。 */
export interface StudioApp {
  id: string
  name: string
  type: string
  description: string | null
  icon: string | null
  published: boolean
  config: Record<string, any>
  createdAt: string
  updatedAt: string
}

export interface WorkflowNode {
  id: string
  type: string
  name: string
  x: number
  y: number
  config: Record<string, any>
}

export interface WorkflowEdge {
  id: string
  source: string
  target: string
  sourceHandle?: string | null
}

export interface WorkflowGraph {
  nodes: WorkflowNode[]
  edges: WorkflowEdge[]
}

export interface WorkflowStep {
  nodeId: string
  nodeName: string
  type: string
  status: string
  input: string
  output: string
  durationMs: number
}

export interface WorkflowRun {
  id: string
  status: string
  input: string
  output: string
  steps: WorkflowStep[]
  error: string | null
  durationMs: number
  startedAt: string
}

export interface AppShare {
  id: string
  appId: string
  name: string
  token: string
  enabled: boolean
  requirePassword: boolean
  expiresAt: string | null
  accessCount: number
  lastAccessAt: string | null
  createdAt: string
}

export interface PublicShare {
  appName: string
  appType: string
  icon: string | null
  description: string | null
  openingMessage: string | null
  requirePassword: boolean
}

export interface ChatLog {
  id: string
  appId: string | null
  source: string
  userId: string | null
  question: string
  answer: string
  promptTokens: number
  completionTokens: number
  feedback: number
  feedbackNote: string | null
  createdAt: string
}

export interface ChatLogStats {
  total: number
  up: number
  down: number
}

export interface TenantMember {
  id: string
  userId: string
  email: string
  displayName: string
  role: string
  createdAt: string
}

export interface WorkflowVersion {
  id: string
  appId: string
  version: number
  note: string | null
  createdBy: string | null
  createdAt: string
}

export interface WorkflowDebugResult {
  nodeId: string
  nodeType: string
  nodeName: string
  output: string
  vars: Record<string, string>
  durationMs: number
}

/** 工作流触发器：定时任务或 Webhook。 */export interface WorkflowTrigger {
  id: string
  appId: string
  type: string
  name: string
  intervalMinutes: number | null
  token: string
  input: string | null
  enabled: boolean
  lastRunAt: string | null
  lastStatus: string | null
  lastError: string | null
  createdAt: string
}

/** HTTP 插件：可被工作流节点与 Agent 复用。 */
export interface Plugin {
  id: string
  name: string
  description: string | null
  type: string
  method: string
  url: string
  headers: Record<string, string>
  schema: string | null
  enabled: boolean
  createdAt: string
  updatedAt: string
}

export interface InvokePluginResult {
  content: string
  status: number
  durationMs: number
}

/** 套餐配额用量。 */
export interface QuotaView {
  plan: string
  monthlyTokens: number
  monthlyRequests: number
  rateLimitPerMinute: number
  usedTokens: number
  usedRequests: number
  tokenUsageRatio: number
  requestUsageRatio: number
  periodStart: string
}

export interface ModelUsage {
  model: string
  requests: number
  tokens: number
}

export interface MetricsOverview {
  requestsToday: number
  tokensToday: number
  requestsThisMonth: number
  tokensThisMonth: number
  topModels: ModelUsage[]
  quota: QuotaView
}

export interface McpTool {
  name: string
  description: string
  inputSchema: Record<string, any>
}

export interface McpServer {
  id: string
  name: string
  endpoint: string
  transport: string
  enabled: boolean
  status: string
  lastError: string | null
  tools: McpTool[]
  headers: Record<string, string>
  createdAt: string
}

export interface SkillParam {
  name: string
  type: string
  description: string
  required: boolean
}

export interface Skill {
  id: string
  name: string
  description: string | null
  category: string
  prompt: string
  params: SkillParam[]
  enabled: boolean
  builtin: boolean
  usageCount: number
  createdAt: string
  updatedAt: string
}

export interface StudioOverview {
  knowledgeBases: number
  documents: number
  apps: number
  chats: number
  workflows: number
  agents: number
  mcpServers: number
  skills: number
  workflowRuns: number
  usage: UsageSummary
  recentApps: StudioApp[]
}
