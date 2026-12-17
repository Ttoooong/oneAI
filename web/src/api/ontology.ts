/**
 * 知识图谱本体 API：空间、类型、组、实例、关系、搜索、图查询、映射、治理、定义包。
 *
 * 类型定义与后端 GraphDtos 一一对应，字段名保持 camelCase 直传。
 */

import { del, get, post, put } from './client'

export interface OntologySpace {
  id: string
  spaceKey: string
  name: string
  description?: string
  icon?: string
  status: string
  objectTypeCount: number
  relationTypeCount: number
  instanceCount: number
  edgeCount: number
  createdAt: string
}

export interface PropertyDef {
  apiName: string
  displayName: string
  propertyType?: string
  required?: boolean
  description?: string
  enumValues?: string[]
  referenceType?: string
}

export interface RelationSpec {
  sourceTypeApiName?: string
  targetTypeApiName?: string
  cardinality?: string
  directed?: boolean
}

export interface ActionSpec {
  parameters?: PropertyDef[]
  validationExpression?: string
  effectDescription?: string
  requiresApproval?: boolean
  /** 执行动作时要写回的属性变更。 */
  effects?: PropertyEffect[]
}

/** 动作执行效果：把 expression 的求值结果写入 property。 */
export interface PropertyEffect {
  property: string
  expression: string
}

export interface FunctionSpec {
  parameters?: PropertyDef[]
  returnType?: string
  body?: string
}

/** 业务规则：条件成立给结论，或条件不成立阻止写入。 */
export interface RuleSpec {
  appliesToTypeApiName?: string
  condition?: string
  consequence?: string
  severity?: string
  enabled?: boolean
  asConstraint?: boolean
}

/** 组织职责。 */
export interface ResponsibilitySpec {
  orgUnit?: string
  role?: string
  duty?: string
  parentApiName?: string
}

/** 流程逻辑。 */
export interface ProcessSpec {
  stage?: string
  order?: number
  owner?: string
  inputs?: string
  outputs?: string
  nextApiName?: string
}

export type OntologyTypeKind =
  | 'OBJECT'
  | 'RELATION'
  | 'ACTION'
  | 'FUNCTION'
  | 'RULE'
  | 'RESPONSIBILITY'
  | 'PROCESS'

export interface OntologyType {
  id: string
  kind: OntologyTypeKind
  apiName: string
  displayName: string
  description?: string
  groupId?: string
  groupName?: string
  status: string
  instanceCount: number
  properties: PropertyDef[]
  relationSpec?: RelationSpec
  actionSpec?: ActionSpec
  functionSpec?: FunctionSpec
  ruleSpec?: RuleSpec
  responsibilitySpec?: ResponsibilitySpec
  processSpec?: ProcessSpec
  createdAt: string
  updatedAt: string
}

export interface OntologyGroup {
  id: string
  groupKey: string
  name: string
  description?: string
  sortOrder: number
  typeCount: number
  createdAt: string
}

export interface OntologyInstance {
  id: string
  typeId: string
  typeApiName: string
  typeDisplayName: string
  businessKey: string
  title: string
  properties: Record<string, unknown>
  source: string
  createdAt: string
  updatedAt: string
}

export interface OntologyEdge {
  id: string
  relationTypeId: string
  relationApiName: string
  relationDisplayName: string
  fromId: string
  fromTitle: string
  toId: string
  toTitle: string
  properties: Record<string, unknown>
  createdAt: string
}

export interface GraphNode {
  id: string
  typeId: string
  typeApiName: string
  typeDisplayName: string
  title: string
  businessKey: string
  hop: number
  properties: Record<string, unknown>
}

export interface GraphEdge {
  id: string
  relationTypeId: string
  relationDisplayName: string
  fromId: string
  toId: string
  forward: boolean
}

export interface GraphSlice {
  nodes: GraphNode[]
  edges: GraphEdge[]
  seedIds: string[]
  truncated: boolean
}

export interface OntologySearchHit {
  kind: string
  id: string
  title: string
  subtitle?: string
  typeApiName?: string
  groupName?: string
  score: number
}

export interface OntologySearchResponse {
  query: string
  total: number
  hits: OntologySearchHit[]
  kindCounts: Record<string, number>
}

export interface OntologyMapping {
  id: string
  name: string
  sourceKind: string
  sourceRef?: string
  targetTypeId?: string
  targetTypeName?: string
  status: string
  lastRunAt?: string
  lastRunSummary?: string
  rules: Record<string, unknown>
  createdAt: string
}

export interface OntologyIssue {
  id: string
  kind: string
  severity: string
  code: string
  message: string
  targetKind?: string
  targetId?: string
  status: string
  createdAt: string
}

export interface OntologyHistory {
  id: string
  targetKind: string
  targetId?: string
  targetName?: string
  action: string
  before: Record<string, unknown>
  after: Record<string, unknown>
  operatorId?: string
  createdAt: string
}

export interface OntologyPackage {
  id: string
  name: string
  version: string
  status: string
  typeCount: number
  groupCount: number
  createdAt: string
  publishedAt?: string
}

export interface OntologyOverview {
  spaceId: string
  spaceName: string
  objectTypes: number
  relationTypes: number
  actionTypes: number
  functions: number
  ruleTypes: number
  responsibilities: number
  processes: number
  groups: number
  instances: number
  edges: number
  mappings: number
  openIssues: number
  openGaps: number
  topTypes: { apiName: string; displayName: string; instanceCount: number }[]
  topRelations: { apiName: string; displayName: string; edgeCount: number }[]
}

// ---------- 实体级语义检索 ----------

export interface EntityVectorHit {
  instanceId: string
  typeId: string
  typeApiName: string
  typeDisplayName: string
  title: string
  businessKey: string
  score: number
}

export interface EntityVectorResponse {
  query: string
  total: number
  hits: EntityVectorHit[]
  indexed: number
}

// ---------- Text2Cypher ----------

export interface CypherResponse {
  engine: string
  cypher: string
  rows: Record<string, unknown>[]
  count: number
  elapsedMs: number
  warnings: string[]
}

// ---------- 推理路径追溯 ----------

export interface OntologyTrace {
  id: string
  spaceId: string
  query: string
  seedTitles: string[]
  nodeCount: number
  edgeCount: number
  factCount: number
  origin: string
  elapsedMs: number
  messageId?: string | null
  useful?: boolean | null
  feedback?: string | null
  createdAt: string
}

export interface OntologyTraceStats {
  total: number
  rated: number
  useful: number
  usefulRate: number
  avgFacts: number
  topSeeds: string[]
}

export interface PageResult<T> {
  items: T[]
  total: number
  page: number
  size: number
  hasMore: boolean
}

export interface ActionExecuteResult {
  actionId: string
  actionName: string
  appliedChanges: string[]
  instance: OntologyInstance
  path: string[]
}

export interface FunctionInvokeResult {
  functionId: string
  functionName: string
  returnType?: string | null
  value: unknown
}

export interface TypeDiff {
  apiName: string
  displayName?: string | null
  kind?: string | null
  changes: string[]
}

export interface PackageDiff {
  packageId: string
  packageName: string
  packageVersion: string
  added: TypeDiff[]
  removed: TypeDiff[]
  changed: TypeDiff[]
  identical: boolean
}

export interface RestoreResult {
  targetKind: string
  targetId: string
  action: string
  message: string
}

export interface GraphHealth {
  engine: string
  instanceCount: number
  edgeCount: number
  graphNodeCount: number
  graphEdgeCount: number
  consistent: boolean
  warnings: string[]
}

export interface GraphRebuildResult {
  engine: string
  instances: number
  edges: number
  elapsedMs: number
}

export interface OntologyTraceDetail {
  summary: OntologyTrace
  slice: GraphSlice
  facts: string[]
  text: string
}

// ---------- 规则推理 ----------

export interface RuleViolation {
  ruleId: string
  ruleName: string
  severity: string
  message: string
  consequence: string
}

export interface RuleInference {
  ruleId: string
  ruleName: string
  conclusion: string
  path: string
}

export interface RuleEvaluationResponse {
  instanceId: string
  instanceTitle: string
  passed: boolean
  violations: RuleViolation[]
  inferences: RuleInference[]
  path: string[]
}

// ---------- 导入导出 ----------

export interface ExportBundle {
  format: string
  spaceKey: string
  spaceName: string
  exportedAt: string
  groupCount: number
  typeCount: number
  instanceCount: number
  edgeCount: number
  payload: Record<string, unknown>
}

export interface ImportResult {
  groups: number
  types: number
  instances: number
  edges: number
  skipped: number
  warnings: string[]
}

export const ontologyApi = {
  spaces: () => get<OntologySpace[]>('/ontology/spaces'),
  createSpace: (body: { spaceKey: string; name: string; description?: string; icon?: string }) =>
    post<OntologySpace>('/ontology/spaces', body),
  updateSpace: (spaceId: string, body: { name?: string; description?: string; icon?: string; status?: string }) =>
    put<OntologySpace>(`/ontology/spaces/${spaceId}`, body),
  removeSpace: (spaceId: string) => del<void>(`/ontology/spaces/${spaceId}`),
  overview: (spaceId: string) => get<OntologyOverview>(`/ontology/spaces/${spaceId}/overview`),

  types: (spaceId: string, kind?: string) =>
    get<OntologyType[]>(`/ontology/spaces/${spaceId}/types${kind ? `?kind=${kind}` : ''}`),
  createType: (spaceId: string, body: Record<string, unknown>) =>
    post<OntologyType>(`/ontology/spaces/${spaceId}/types`, body),
  updateType: (typeId: string, body: Record<string, unknown>) =>
    put<OntologyType>(`/ontology/types/${typeId}`, body),
  removeType: (typeId: string) => del<void>(`/ontology/types/${typeId}`),

  groups: (spaceId: string) => get<OntologyGroup[]>(`/ontology/spaces/${spaceId}/groups`),
  createGroup: (spaceId: string, body: { groupKey: string; name: string; description?: string; sortOrder?: number }) =>
    post<OntologyGroup>(`/ontology/spaces/${spaceId}/groups`, body),
  removeGroup: (groupId: string) => del<void>(`/ontology/groups/${groupId}`),

  instances: (spaceId: string, options?: { typeId?: string; keyword?: string; page?: number; size?: number }) => {
    const params = new URLSearchParams()
    if (options?.typeId) {
      params.set('typeId', options.typeId)
    }
    if (options?.keyword) {
      params.set('keyword', options.keyword)
    }
    params.set('page', String(options?.page ?? 0))
    params.set('size', String(options?.size ?? 50))
    return get<PageResult<OntologyInstance>>(`/ontology/spaces/${spaceId}/instances?${params.toString()}`)
  },
  createInstance: (spaceId: string, body: {
    typeId: string
    businessKey: string
    title: string
    properties?: Record<string, unknown>
  }) => post<OntologyInstance>(`/ontology/spaces/${spaceId}/instances`, body),
  updateInstance: (instanceId: string, body: { title?: string; properties?: Record<string, unknown> }) =>
    put<OntologyInstance>(`/ontology/instances/${instanceId}`, body),
  removeInstance: (instanceId: string) => del<void>(`/ontology/instances/${instanceId}`),

  edges: (spaceId: string, options?: { instanceId?: string; page?: number; size?: number }) => {
    const params = new URLSearchParams()
    if (options?.instanceId) {
      params.set('instanceId', options.instanceId)
    }
    params.set('page', String(options?.page ?? 0))
    params.set('size', String(options?.size ?? 100))
    return get<PageResult<OntologyEdge>>(`/ontology/spaces/${spaceId}/edges?${params.toString()}`)
  },
  createEdge: (spaceId: string, body: { relationTypeId: string; fromId: string; toId: string }) =>
    post<OntologyEdge>(`/ontology/spaces/${spaceId}/edges`, body),
  removeEdge: (edgeId: string) => del<void>(`/ontology/edges/${edgeId}`),

  /** 画布专用有界子图：限制节点规模，避免全量加载。 */
  slice: (spaceId: string, options?: { typeId?: string; keyword?: string; limit?: number }) => {
    const params = new URLSearchParams()
    if (options?.typeId) {
      params.set('typeId', options.typeId)
    }
    if (options?.keyword) {
      params.set('keyword', options.keyword)
    }
    params.set('limit', String(options?.limit ?? 200))
    return get<GraphSlice>(`/ontology/spaces/${spaceId}/graph/slice?${params.toString()}`)
  },

  search: (spaceId: string, q: string, limit = 20) =>
    get<OntologySearchResponse>(`/ontology/spaces/${spaceId}/search?q=${encodeURIComponent(q)}&limit=${limit}`),
  expand: (spaceId: string, body: { seedIds: string[]; maxHops?: number; nodeLimit?: number }) =>
    post<GraphSlice>(`/ontology/spaces/${spaceId}/graph/expand`, body),
  engine: (spaceId: string) =>
    get<{ engine: string; spaceId: string; neo4jEnabled: boolean }>(`/ontology/spaces/${spaceId}/graph/engine`),

  mappings: (spaceId: string) => get<OntologyMapping[]>(`/ontology/spaces/${spaceId}/mappings`),
  createMapping: (spaceId: string, body: {
    name: string
    sourceKind: string
    sourceRef?: string
    targetTypeId?: string
    rules?: Record<string, unknown>
  }) => post<OntologyMapping>(`/ontology/spaces/${spaceId}/mappings`, body),
  removeMapping: (mappingId: string) => del<void>(`/ontology/mappings/${mappingId}`),
  runMapping: (mappingId: string, body: { text?: string; maxChunks?: number }) =>
    post<{ status: string; createdObjects: number; createdRelations: number; skipped: number; summary: string }>(
      `/ontology/mappings/${mappingId}/run`, body),

  issues: (spaceId: string, kind?: string) =>
    get<OntologyIssue[]>(`/ontology/spaces/${spaceId}/issues${kind ? `?kind=${kind}` : ''}`),
  analyze: (spaceId: string) => post<OntologyIssue[]>(`/ontology/spaces/${spaceId}/issues/analyze`),
  updateIssue: (issueId: string, status: string) =>
    put<OntologyIssue>(`/ontology/issues/${issueId}/status?status=${status}`),
  cleanup: (spaceId: string) =>
    post<{ removedInstances: number; removedEdges: number; resolvedIssues: number }>(
      `/ontology/spaces/${spaceId}/cleanup`),

  history: (spaceId: string, limit = 50) =>
    get<OntologyHistory[]>(`/ontology/spaces/${spaceId}/history?limit=${limit}`),

  packages: (spaceId: string) => get<OntologyPackage[]>(`/ontology/spaces/${spaceId}/packages`),
  createPackage: (spaceId: string, body: { name: string; version?: string }) =>
    post<OntologyPackage>(`/ontology/spaces/${spaceId}/packages`, body),
  publishPackage: (packageId: string) => post<OntologyPackage>(`/ontology/packages/${packageId}/publish`),
  removePackage: (packageId: string) => del<void>(`/ontology/packages/${packageId}`),

  // ---------- 实体级语义检索 ----------
  vectorSearch: (spaceId: string, q: string, typeId?: string, topK = 10) => {
    const params = new URLSearchParams({ q, topK: String(topK) })
    if (typeId) {
      params.set('typeId', typeId)
    }
    return get<EntityVectorResponse>(`/ontology/spaces/${spaceId}/vector-search?${params.toString()}`)
  },

  // ---------- Text2Cypher ----------
  cypher: (spaceId: string, body: { question?: string; cypher?: string; limit?: number }) =>
    post<CypherResponse>(`/ontology/spaces/${spaceId}/cypher`, body),
  cypherSchema: (spaceId: string) =>
    get<{ engine: string; schema: string }>(`/ontology/spaces/${spaceId}/cypher/schema`),

  // ---------- 推理路径追溯 ----------
  traces: (spaceId: string, limit = 50) =>
    get<OntologyTrace[]>(`/ontology/spaces/${spaceId}/traces?limit=${limit}`),
  traceDetail: (traceId: string) => get<OntologyTraceDetail>(`/ontology/traces/${traceId}`),
  clearTraces: (spaceId: string) => del<void>(`/ontology/spaces/${spaceId}/traces`),

  // ---------- 规则推理 ----------
  evaluateRules: (spaceId: string, instanceId: string) =>
    post<RuleEvaluationResponse>(`/ontology/spaces/${spaceId}/rules/evaluate`, { instanceId }),
  evaluateAction: (typeId: string, properties: Record<string, unknown>) =>
    post<RuleEvaluationResponse>(`/ontology/types/${typeId}/actions/evaluate`, properties),

  // ---------- 动作与函数运行时 ----------
  executeAction: (typeId: string, body: {
    instanceId: string
    parameters?: Record<string, unknown>
    approved?: boolean
  }) => post<ActionExecuteResult>(`/ontology/types/${typeId}/actions/execute`, body),
  invokeFunction: (typeId: string, parameters: Record<string, unknown>) =>
    post<FunctionInvokeResult>(`/ontology/types/${typeId}/functions/invoke`, { parameters }),

  // ---------- 版本与回滚 ----------
  diffPackage: (packageId: string) => get<PackageDiff>(`/ontology/packages/${packageId}/diff`),
  restorePackage: (packageId: string) =>
    post<RestoreResult>(`/ontology/packages/${packageId}/restore`),
  restoreHistory: (historyId: string) =>
    post<RestoreResult>(`/ontology/history/${historyId}/restore`),

  // ---------- 图引擎运维 ----------
  graphHealth: (spaceId: string) => get<GraphHealth>(`/ontology/spaces/${spaceId}/graph/health`),
  rebuildGraph: (spaceId: string) =>
    post<GraphRebuildResult>(`/ontology/spaces/${spaceId}/graph/rebuild`),

  // ---------- 推理反馈 ----------
  traceFeedback: (traceId: string, body: { useful: boolean; comment?: string }) =>
    post<OntologyTrace>(`/ontology/traces/${traceId}/feedback`, body),
  traceStats: (spaceId: string) =>
    get<OntologyTraceStats>(`/ontology/spaces/${spaceId}/traces/stats`),

  // ---------- 导入导出 ----------
  exportSpace: (spaceId: string) => get<ExportBundle>(`/ontology/spaces/${spaceId}/export`),
  importSpace: (spaceId: string, body: { bundle: Record<string, unknown>; overwrite?: boolean }) =>
    post<ImportResult>(`/ontology/spaces/${spaceId}/import`, body)
}
