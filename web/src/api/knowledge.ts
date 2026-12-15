/**
 * 知识库 API：知识库、文档、分块、检索与成员。
 */

import { del, get, post, put, request } from './client'
import type {
  ChunkView,
  DocumentView,
  KbAnnotation,
  KbMember,
  KbSettings,
  KbView,
  SearchResponse,
  WebSource
} from './types'

export const kbApi = {
  list: () => get<KbView[]>('/knowledge-bases'),
  get: (kbId: string) => get<KbView>(`/knowledge-bases/${kbId}`),
  create: (body: {
    name: string
    description?: string
    type?: string
    parentId?: string
    settings?: Partial<KbSettings>
    tags?: string[]
  }) => post<KbView>('/knowledge-bases', body),
  update: (kbId: string, body: {
    name?: string
    description?: string
    settings?: Partial<KbSettings>
    tags?: string[]
  }) => put<KbView>(`/knowledge-bases/${kbId}`, body),
  remove: (kbId: string) => del<void>(`/knowledge-bases/${kbId}`),
  move: (kbId: string, parentId: string | null) =>
    put<KbView>(`/knowledge-bases/${kbId}/move?parentId=${encodeURIComponent(parentId || '')}`, {}),

  webSources: (kbId: string) => get<WebSource[]>(`/knowledge-bases/${kbId}/web-sources`),
  createWebSource: (kbId: string, body: { url: string; name?: string; intervalMinutes?: number }) =>
    post<WebSource>(`/knowledge-bases/${kbId}/web-sources`, body),
  syncWebSource: (kbId: string, sourceId: string) =>
    post<WebSource>(`/knowledge-bases/${kbId}/web-sources/${sourceId}/sync`),
  deleteWebSource: (kbId: string, sourceId: string) =>
    del<void>(`/knowledge-bases/${kbId}/web-sources/${sourceId}`),

  annotations: (kbId: string) => get<KbAnnotation[]>(`/knowledge-bases/${kbId}/annotations`),
  createAnnotation: (kbId: string, body: {
    chunkId: string
    question?: string
    correction: string
    note?: string
  }) => post<KbAnnotation>(`/knowledge-bases/${kbId}/annotations`, body),
  applyAnnotation: (kbId: string, annotationId: string) =>
    post<KbAnnotation>(`/knowledge-bases/${kbId}/annotations/${annotationId}/apply`),
  rejectAnnotation: (kbId: string, annotationId: string) =>
    post<KbAnnotation>(`/knowledge-bases/${kbId}/annotations/${annotationId}/reject`),

  documents: (kbId: string) => get<DocumentView[]>(`/knowledge-bases/${kbId}/documents`),
  deleteDocument: (kbId: string, documentId: string) =>
    del<void>(`/knowledge-bases/${kbId}/documents/${documentId}`),
  retrain: (kbId: string, documentId: string) =>
    post<DocumentView>(`/knowledge-bases/${kbId}/documents/${documentId}/retrain`),

  ingestText: (kbId: string, body: { name: string; content: string; folderId?: string; tags?: string[] }) =>
    post<DocumentView>(`/knowledge-bases/${kbId}/documents/text`, body),
  ingestFile: (kbId: string, body: { fileId: string; folderId?: string; tags?: string[] }) =>
    post<DocumentView>(`/knowledge-bases/${kbId}/documents/file`, body),
  ingestLink: (kbId: string, body: { url: string; folderId?: string; tags?: string[] }) =>
    post<DocumentView>(`/knowledge-bases/${kbId}/documents/link`, body),

  chunks: (kbId: string, documentId: string) =>
    get<ChunkView[]>(`/knowledge-bases/${kbId}/documents/${documentId}/chunks`),
  addChunk: (kbId: string, documentId: string, body: { content: string; question?: string }) =>
    post<ChunkView>(`/knowledge-bases/${kbId}/documents/${documentId}/chunks`, body),
  updateChunk: (kbId: string, chunkId: string, body: { content?: string; question?: string; enabled?: boolean }) =>
    put<ChunkView>(`/knowledge-bases/${kbId}/chunks/${chunkId}`, body),
  deleteChunk: (kbId: string, chunkId: string) => del<void>(`/knowledge-bases/${kbId}/chunks/${chunkId}`),

  search: (kbId: string, body: {
    query: string
    topK?: number
    mode?: string
    similarity?: number
    rerank?: boolean
    queryExtension?: boolean
    tags?: string[]
  }) => post<SearchResponse>(`/knowledge-bases/${kbId}/search`, body),

  members: (kbId: string) => get<KbMember[]>(`/knowledge-bases/${kbId}/members`),
  addMember: (kbId: string, body: { email: string; role?: string }) =>
    post<KbMember>(`/knowledge-bases/${kbId}/members`, body),
  changeRole: (kbId: string, memberId: string, role: string) =>
    request<KbMember>(`/knowledge-bases/${kbId}/members/${memberId}?role=${encodeURIComponent(role)}`, {
      method: 'PUT'
    }),
  removeMember: (kbId: string, memberId: string) =>
    del<void>(`/knowledge-bases/${kbId}/members/${memberId}`)
}
