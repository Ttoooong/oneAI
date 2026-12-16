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

/** 网页同步数据源。 */
export interface WebSource {
  id: string
  kbId: string
  url: string
  intervalMinutes: number
  enabled: boolean
  lastStatus: string | null
  lastError: string | null
  lastSyncAt: string | null
  documentId: string | null
  createdAt: string
}

/** 标注纠错。 */
export interface KbAnnotation {
  id: string
  kbId: string
  documentId: string | null
  chunkId: string | null
  question: string | null
  originalAnswer: string | null
  correctedAnswer: string
  status: string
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

export interface ApiKeyView {
  id: string
  name: string
  prefix: string
  createdAt: string
  lastUsedAt: string | null
}

export interface CreatedApiKey {
  id: string
  name: string
  prefix: string
  plainKey: string
  createdAt: string
}

export interface UsageSummary {
  promptTokens: number
  completionTokens: number
  totalTokens: number
  requestCount: number
  since: string
  totalCost: number
  estimatedCount: number
}

export interface UsageItem {
  id: string
  kind: string
  model: string
  promptTokens: number
  completionTokens: number
  cost: number
  estimated: boolean
  requestId: string | null
  createdAt: string
}

export interface UsageResponse {
  summary: UsageSummary
  items: UsageItem[]
}

/** 账单汇总。 */
export interface ModelBill {
  model: string
  promptTokens: number
  completionTokens: number
  requests: number
  cost: number
}

export interface DailyBill {
  date: string
  tokens: number
  requests: number
  cost: number
}

export interface BillingSummary {
  since: string
  totalCost: number
  totalTokens: number
  requests: number
  estimatedCount: number
  byModel: ModelBill[]
  byDay: DailyBill[]
}

/** 模型目录与路由。 */
export interface ModelProvider {
  id: string
  name: string
  protocol: string
  baseUrl: string | null
  hasCredential: boolean
  enabled: boolean
  createdAt: string
}

export interface ModelDefinition {
  id: string
  providerId: string
  providerName: string
  modelKey: string
  displayName: string
  capability: string
  contextWindow: number
  inputPricePerMillion: number | null
  outputPricePerMillion: number | null
  enabled: boolean
  createdAt: string
}

export interface RouteTarget {
  modelId: string
  priority: number
  weight: number
}

export interface ModelRoute {
  id: string
  alias: string
  strategy: string
  targets: RouteTarget[]
  enabled: boolean
  createdAt: string
}

export interface ModelCatalog {
  providers: ModelProvider[]
  definitions: ModelDefinition[]
  routes: ModelRoute[]
}

export interface AuditLogItem {
  id: string
  actorId: string | null
  action: string
  resource: string
  resourceId: string | null
  requestId: string | null
  detail: string | null
  createdAt: string
}

export interface AuditLogResponse {
  items: AuditLogItem[]
}

/** 知识图谱。 */
export interface GraphNode {
  id: string
  name: string
  type: string
  properties: Record<string, unknown>
}

export interface GraphEdge {
  id: string
  sourceId: string
  targetId: string
  sourceName: string
  targetName: string
  type: string
  weight: number
  sourceChunkId: string | null
}

export interface GraphData {
  nodes: GraphNode[]
  edges: GraphEdge[]
}

export interface GraphStats {
  nodeCount: number
  edgeCount: number
}

export interface GraphSnippet {
  chunkId: string
  documentId: string
  content: string
  nodeName: string
}

export interface GraphSearchResult {
  query: string
  nodes: GraphNode[]
  edges: GraphEdge[]
  snippets: GraphSnippet[]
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
  lastCheckedAt: string | null
  consecutiveFailures: number
  createdAt: string
}

export interface AggregateMcpTool {
  serverId: string
  serverName: string
  name: string
  description: string
  inputSchema: Record<string, any>
}

export interface QuotaPolicy {
  id: string
  scope: string
  target: string
  limitPerMinute: number
  enabled: boolean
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
  publishedVersion: number
  createdAt: string
  updatedAt: string
}

export interface SkillVersion {
  id: string
  skillId: string
  version: number
  prompt: string
  params: SkillParam[]
  changelog: string | null
  publishedBy: string | null
  publishedAt: string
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

/** 门户条目：已发布应用的对外展示信息。 */
export interface PortalItem {
  id: string
  name: string
  type: string
  description: string | null
  icon: string | null
  openingMessage: string
  updatedAt: string
}

/** 门户列表：已发布应用 + 草稿数量。 */
export interface Portal {
  published: PortalItem[]
  draftCount: number
}

/** 应用对话日志。 */
export interface ChatLog {
  id: string
  appId: string
  question: string
  answer: string
  feedback: string | null
  feedbackComment: string | null
  createdAt: string
}

/** 工作流触发器。 */
export interface WorkflowTrigger {
  id: string
  appId: string
  type: string
  cron: string | null
  token: string
  hookPath: string | null
  input: string | null
  enabled: boolean
  lastRunAt: string | null
  createdAt: string
}

export interface PluginParam {
  name: string
  type: string
  description: string
  required: boolean
}

/** HTTP 插件。 */
export interface Plugin {
  id: string
  name: string
  description: string | null
  method: string
  url: string
  headers: Record<string, string>
  bodyTemplate: string | null
  params: PluginParam[]
  enabled: boolean
  createdAt: string
  updatedAt: string
}

export interface Workspace {
  id: string
  name: string
  slug: string
  role: string
  current: boolean
}

export interface Invite {
  id: string
  token: string
  tenantId: string
  tenantName: string | null
  email: string | null
  role: string
  status: string
  expiresAt: string
  createdAt: string
}

export interface InvitePreview {
  tenantName: string
  email: string | null
  role: string
  status: string
  expiresAt: string
}

export interface Quota {
  monthlyTokens: number
  usedTokens: number
  monthlyRequests: number
  usedRequests: number
  rpm: number
  usedRpm: number
  windowMinutes: number
}

export interface MetricsPoint {
  date: string
  requests: number
  tokens: number
}

export interface Metrics {
  apps: number
  chats: number
  workflowRuns: number
  failedRuns: number
  documents: number
  chunks: number
  tokensThisMonth: number
  requestsThisMonth: number
  daily: MetricsPoint[]
}
