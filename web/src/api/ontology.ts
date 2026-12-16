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
}

export interface FunctionSpec {
  parameters?: PropertyDef[]
  returnType?: string
  body?: string
}

export interface OntologyType {
  id: string
  kind: 'OBJECT' | 'RELATION' | 'ACTION' | 'FUNCTION'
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
  groups: number
  instances: number
  edges: number
  mappings: number
  openIssues: number
  openGaps: number
  topTypes: { apiName: string; displayName: string; instanceCount: number }[]
  topRelations: { apiName: string; displayName: string; edgeCount: number }[]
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

  instances: (spaceId: string, typeId?: string) =>
    get<OntologyInstance[]>(`/ontology/spaces/${spaceId}/instances${typeId ? `?typeId=${typeId}` : ''}`),
  createInstance: (spaceId: string, body: {
    typeId: string
    businessKey: string
    title: string
    properties?: Record<string, unknown>
  }) => post<OntologyInstance>(`/ontology/spaces/${spaceId}/instances`, body),
  updateInstance: (instanceId: string, body: { title?: string; properties?: Record<string, unknown> }) =>
    put<OntologyInstance>(`/ontology/instances/${instanceId}`, body),
  removeInstance: (instanceId: string) => del<void>(`/ontology/instances/${instanceId}`),

  edges: (spaceId: string, instanceId?: string) =>
    get<OntologyEdge[]>(`/ontology/spaces/${spaceId}/edges${instanceId ? `?instanceId=${instanceId}` : ''}`),
  createEdge: (spaceId: string, body: { relationTypeId: string; fromId: string; toId: string }) =>
    post<OntologyEdge>(`/ontology/spaces/${spaceId}/edges`, body),
  removeEdge: (edgeId: string) => del<void>(`/ontology/edges/${edgeId}`),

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
  removePackage: (packageId: string) => del<void>(`/ontology/packages/${packageId}`)
}
