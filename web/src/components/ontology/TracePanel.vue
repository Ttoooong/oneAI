<template>
  <div class="panel-wrap">
    <header class="panel-head">
      <div>
        <h2>推理路径追溯</h2>
        <p>每次 GraphRAG 检索都会留下当时的种子、子图与事实，用于回答「这条结论从哪来」。</p>
      </div>
      <div class="head-actions">
        <button class="btn btn-sm" :disabled="loading" @click="load">刷新</button>
        <button class="btn btn-sm btn-danger" :disabled="!traces.length" @click="clearAll">清空</button>
      </div>
    </header>

    <div v-if="error" class="alert-error">{{ error }}</div>

    <div v-if="!traces.length" class="empty">
      还没有推理轨迹。发起一次对话或运行带图谱节点的工作流后，这里会记录检索依据。
    </div>

    <div v-else class="trace-layout">
      <aside class="trace-list">
        <button
          v-for="trace in traces"
          :key="trace.id"
          :class="['trace-item', { active: selectedId === trace.id }]"
          @click="openTrace(trace.id)"
        >
          <div class="trace-query">{{ trace.query }}</div>
          <div class="trace-meta">
            <span class="tag">{{ originText(trace.origin) }}</span>
            <span>{{ trace.nodeCount }} 节点 / {{ trace.edgeCount }} 关系</span>
            <span>{{ formatTime(trace.createdAt) }}</span>
          </div>
        </button>
      </aside>

      <section class="trace-detail">
        <div v-if="!detail" class="empty-line">选择左侧一条轨迹查看依据。</div>
        <template v-else>
          <div class="detail-head">
            <div>
              <h3>{{ detail.summary.query }}</h3>
              <p>
                种子：{{ detail.summary.seedTitles.join('、') || '无' }}
                <span class="sep">·</span>
                耗时 {{ detail.summary.elapsedMs }}ms
                <span class="sep">·</span>
                来源 {{ originText(detail.summary.origin) }}
              </p>
            </div>
          </div>

          <div class="graph-box">
            <GraphCanvas :slice="detail.slice" :show-edge-labels="true" empty-text="该轨迹没有子图快照。" />
          </div>

          <div class="facts-block">
            <div class="facts-title">拼进提示词的本体事实（{{ detail.facts.length }} 条）</div>
            <ul v-if="detail.facts.length" class="fact-list">
              <li v-for="(fact, index) in detail.facts" :key="index">{{ fact }}</li>
            </ul>
            <div v-else class="empty-line">没有关系事实，仅命中实体。</div>
          </div>

          <details class="raw-block">
            <summary>查看完整上下文文本</summary>
            <pre class="raw-text">{{ detail.text }}</pre>
          </details>
        </template>
      </section>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { ontologyApi, type OntologyTrace, type OntologyTraceDetail } from '@/api/ontology'
import GraphCanvas from './GraphCanvas.vue'

const props = defineProps<{ spaceId: string }>()

const traces = ref<OntologyTrace[]>([])
const detail = ref<OntologyTraceDetail | null>(null)
const selectedId = ref('')
const loading = ref(false)
const error = ref('')

onMounted(load)
watch(() => props.spaceId, load)

async function load() {
  if (!props.spaceId) {
    return
  }
  loading.value = true
  error.value = ''
  try {
    traces.value = await ontologyApi.traces(props.spaceId, 50)
    if (selectedId.value && !traces.value.some((item) => item.id === selectedId.value)) {
      selectedId.value = ''
      detail.value = null
    }
    if (!selectedId.value && traces.value.length) {
      await openTrace(traces.value[0].id)
    }
  } catch (e) {
    error.value = e instanceof Error ? e.message : '加载推理轨迹失败'
  } finally {
    loading.value = false
  }
}

async function openTrace(traceId: string) {
  selectedId.value = traceId
  try {
    detail.value = await ontologyApi.traceDetail(traceId)
  } catch (e) {
    error.value = e instanceof Error ? e.message : '读取轨迹详情失败'
    detail.value = null
  }
}

async function clearAll() {
  if (!window.confirm('确定清空当前空间的全部推理轨迹？')) {
    return
  }
  try {
    await ontologyApi.clearTraces(props.spaceId)
    traces.value = []
    detail.value = null
    selectedId.value = ''
  } catch (e) {
    error.value = e instanceof Error ? e.message : '清空失败'
  }
}

function originText(origin: string) {
  switch (origin) {
    case 'CHAT':
      return '对话'
    case 'WORKFLOW':
      return '工作流'
    case 'TEXT2CYPHER':
      return 'Text2Cypher'
    default:
      return '手工'
  }
}

function formatTime(value: string) {
  if (!value) {
    return '-'
  }
  return value.replace('T', ' ').slice(0, 19)
}
</script>

<style scoped>
.panel-wrap {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.panel-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.panel-head h2 {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
}

.panel-head p {
  margin: 4px 0 0;
  font-size: 12.5px;
  color: var(--text-muted);
}

.head-actions {
  display: flex;
  gap: 8px;
}

.empty {
  padding: 32px;
  text-align: center;
  font-size: 13px;
  color: var(--text-subtle);
  background: var(--surface);
  border: 1px dashed var(--border);
  border-radius: var(--radius);
}

.trace-layout {
  display: grid;
  grid-template-columns: 280px minmax(0, 1fr);
  gap: 14px;
  align-items: start;
}

.trace-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  max-height: 70vh;
  overflow: auto;
  padding: 8px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
}

.trace-item {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 10px;
  border: 1px solid transparent;
  border-radius: var(--radius-sm);
  background: transparent;
  text-align: left;
  cursor: pointer;
}

.trace-item:hover {
  background: var(--surface-muted);
}

.trace-item.active {
  border-color: var(--primary);
  background: var(--primary-soft);
}

.trace-query {
  font-size: 13px;
  color: var(--text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.trace-meta {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  font-size: 11px;
  color: var(--text-subtle);
}

.trace-detail {
  display: flex;
  flex-direction: column;
  gap: 14px;
  min-width: 0;
}

.detail-head h3 {
  margin: 0;
  font-size: 15px;
}

.detail-head p {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--text-muted);
}

.sep {
  margin: 0 6px;
  color: var(--text-subtle);
}

.graph-box {
  height: 320px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
  overflow: hidden;
}

.facts-block {
  padding: 14px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
}

.facts-title {
  margin-bottom: 8px;
  font-size: 12.5px;
  font-weight: 500;
  color: var(--text-muted);
}

.fact-list {
  margin: 0;
  padding-left: 18px;
  font-size: 12.5px;
  line-height: 1.8;
  color: var(--text);
}

.raw-block {
  padding: 12px 14px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
}

.raw-block summary {
  cursor: pointer;
  font-size: 12.5px;
  color: var(--text-muted);
}

.raw-text {
  margin: 10px 0 0;
  max-height: 300px;
  overflow: auto;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 11.5px;
  line-height: 1.6;
  white-space: pre-wrap;
}

.empty-line {
  padding: 24px;
  text-align: center;
  font-size: 12.5px;
  color: var(--text-subtle);
}

@media (max-width: 960px) {
  .trace-layout {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
