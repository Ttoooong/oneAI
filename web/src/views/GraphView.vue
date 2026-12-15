<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">知识图谱</h1>
        <p class="page-sub">从知识库文本抽取实体与关系，并支持图谱增强检索（实体命中 + 多跳扩展）</p>
      </div>
      <div class="row">
        <select v-model="kbId" class="select" style="min-width: 200px" @change="onKbChange">
          <option value="">选择知识库</option>
          <option v-for="kb in kbs" :key="kb.id" :value="kb.id">{{ kb.name }}</option>
        </select>
      </div>
    </div>

    <div v-if="error" class="alert alert-error">{{ error }}</div>
    <div v-if="notice" class="alert alert-success">{{ notice }}</div>
    <div v-if="!kbId" class="card empty">先选择一个知识库</div>

    <template v-else>
      <div class="stat-grid">
        <div class="card card-pad stat">
          <div class="stat-label">实体节点</div>
          <div class="stat-value">{{ stats.nodeCount }}</div>
        </div>
        <div class="card card-pad stat">
          <div class="stat-label">关系边</div>
          <div class="stat-value">{{ stats.edgeCount }}</div>
        </div>
        <div class="card card-pad stat">
          <div class="stat-label">文档数</div>
          <div class="stat-value">{{ documents.length }}</div>
        </div>
      </div>

      <section class="card card-pad">
        <h2 class="section-title">抽取入库</h2>
        <textarea v-model="ingestText" class="textarea" rows="3"
          placeholder="粘贴一段文本，例如：RAG 依赖 向量数据库。知识图谱 包含 实体和关系。" />
        <div class="row row-wrap mt-16">
          <button class="btn btn-primary" :disabled="ingesting || !ingestText.trim()" @click="ingest">
            {{ ingesting ? '抽取中...' : '抽取文本' }}
          </button>
          <select v-model="documentId" class="select" style="max-width: 240px">
            <option value="">或选择整篇文档</option>
            <option v-for="doc in documents" :key="doc.id" :value="doc.id">{{ doc.name }}</option>
          </select>
          <button class="btn" :disabled="ingesting || !documentId" @click="ingestDocument">
            抽取文档全部分块
          </button>
          <span class="space" />
          <button class="btn btn-danger" :disabled="!stats.nodeCount" @click="clearGraph">清空图谱</button>
        </div>
      </section>

      <section class="card card-pad">
        <h2 class="section-title">图谱增强检索</h2>
        <div class="row row-wrap">
          <input v-model="query" class="input" style="max-width: 320px" placeholder="查询实体，例如 向量数据库" />
          <select v-model.number="depth" class="select" style="max-width: 120px">
            <option :value="1">1 跳</option>
            <option :value="2">2 跳</option>
            <option :value="3">3 跳</option>
          </select>
          <button class="btn btn-primary" :disabled="searching || !query.trim()" @click="search">
            {{ searching ? '检索中...' : '检索' }}
          </button>
        </div>

        <div v-if="result" class="mt-16">
          <div class="muted">命中 {{ result.nodes.length }} 个节点、{{ result.edges.length }} 条关系、{{ result.snippets.length }} 段原文</div>
          <div class="chips mt-16">
            <span v-for="node in result.nodes" :key="node.id" class="tag tag-ready">{{ node.name }}</span>
          </div>
          <div v-if="result.snippets.length" class="snippets">
            <div v-for="snippet in result.snippets" :key="snippet.chunkId" class="snippet">
              <div class="snippet-head">
                <span class="tag">{{ snippet.nodeName || '关联分块' }}</span>
                <span class="muted">{{ snippet.documentId }}</span>
              </div>
              <p>{{ snippet.content }}</p>
            </div>
          </div>
        </div>
      </section>

      <section class="card card-pad">
        <h2 class="section-title">关系列表（最多 500 条）</h2>
        <table v-if="graph.edges.length">
          <thead>
            <tr>
              <th>来源</th>
              <th>关系</th>
              <th>目标</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="edge in graph.edges" :key="edge.id">
              <td>{{ edge.sourceName || edge.sourceId }}</td>
              <td><span class="tag tag-mcp">{{ edge.type }}</span></td>
              <td>{{ edge.targetName || edge.targetId }}</td>
            </tr>
          </tbody>
        </table>
        <div v-else class="empty">暂无关系，先抽取一段文本或文档</div>
      </section>
    </template>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { kbApi } from '@/api/knowledge'
import { ApiRequestError } from '@/api/client'
import type { DocumentView, GraphData, GraphSearchResult, GraphStats, KbView } from '@/api/types'

const kbs = ref<KbView[]>([])
const documents = ref<DocumentView[]>([])
const kbId = ref('')
const graph = ref<GraphData>({ nodes: [], edges: [] })
const stats = ref<GraphStats>({ nodeCount: 0, edgeCount: 0 })
const ingestText = ref('')
const documentId = ref('')
const query = ref('')
const depth = ref(1)
const result = ref<GraphSearchResult | null>(null)
const error = ref('')
const notice = ref('')
const ingesting = ref(false)
const searching = ref(false)

onMounted(async () => {
  try {
    kbs.value = await kbApi.list()
    if (kbs.value.length) {
      kbId.value = kbs.value[0].id
      await onKbChange()
    }
  } catch (ex) {
    error.value = messageOf(ex, '加载知识库失败')
  }
})

async function onKbChange() {
  error.value = ''
  result.value = null
  if (!kbId.value) {
    return
  }
  try {
    const [graphData, statsData, documentList] = await Promise.all([
      kbApi.graph(kbId.value),
      kbApi.graphStats(kbId.value),
      kbApi.documents(kbId.value)
    ])
    graph.value = graphData
    stats.value = statsData
    documents.value = documentList
  } catch (ex) {
    error.value = messageOf(ex, '加载图谱失败')
  }
}

async function ingest() {
  ingesting.value = true
  error.value = ''
  try {
    const summary = await kbApi.graphIngest(kbId.value, { text: ingestText.value })
    notice.value = `抽取完成：${summary.entities} 个实体、${summary.relations} 条关系`
    ingestText.value = ''
    await onKbChange()
  } catch (ex) {
    error.value = messageOf(ex, '抽取失败')
  } finally {
    ingesting.value = false
  }
}

async function ingestDocument() {
  ingesting.value = true
  error.value = ''
  try {
    const summary = await kbApi.graphIngest(kbId.value, { documentId: documentId.value })
    notice.value = `文档抽取完成：${summary.entities} 个实体、${summary.relations} 条关系`
    await onKbChange()
  } catch (ex) {
    error.value = messageOf(ex, '文档抽取失败')
  } finally {
    ingesting.value = false
  }
}

async function search() {
  searching.value = true
  error.value = ''
  result.value = null
  try {
    result.value = await kbApi.graphSearch(kbId.value, { query: query.value.trim(), depth: depth.value })
  } catch (ex) {
    error.value = messageOf(ex, '检索失败')
  } finally {
    searching.value = false
  }
}

async function clearGraph() {
  if (!window.confirm('确定清空当前知识库的图谱？')) {
    return
  }
  try {
    await kbApi.clearGraph(kbId.value)
    notice.value = '图谱已清空'
    result.value = null
    await onKbChange()
  } catch (ex) {
    error.value = messageOf(ex, '清空失败')
  }
}

function messageOf(ex: unknown, fallback: string) {
  return ex instanceof ApiRequestError ? ex.message : fallback
}
</script>

<style scoped>
.stat-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(160px, 1fr));
  gap: 12px;
  margin-bottom: 16px;
}

.stat-label {
  font-size: 12px;
  color: var(--text-muted);
}

.stat-value {
  font-size: 24px;
  font-weight: 600;
}

.section-title {
  margin: 0 0 14px;
  font-size: 15px;
  font-weight: 600;
}

section.card {
  margin-bottom: 16px;
}

.muted {
  color: var(--text-muted);
}

.chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.snippets {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin-top: 14px;
}

.snippet {
  border: 1px solid var(--border);
  border-radius: 8px;
  padding: 10px 12px;
  background: #fafbfc;
}

.snippet-head {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
}

.snippet p {
  margin: 8px 0 0;
  font-size: 13px;
  line-height: 1.6;
  white-space: pre-wrap;
}
</style>
