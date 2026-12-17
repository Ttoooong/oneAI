<template>
  <div class="panel-wrap">
    <header class="panel-head">
      <div>
        <h2>事实链回溯</h2>
        <p>每次问答留下的检索依据都在这里：命中了哪些事实、沿哪些关系走的、拼给了模型什么。</p>
      </div>
      <div class="head-actions">
        <button class="btn btn-sm" :disabled="loading" @click="load">刷新</button>
        <button class="btn btn-sm btn-danger" :disabled="!traces.length" @click="clearAll">清空</button>
      </div>
    </header>

    <div v-if="error" class="alert-error">{{ error }}</div>

    <div v-if="stats" class="stat-strip">
      <div class="stat-item"><strong>{{ stats.total }}</strong><span>轨迹总数</span></div>
      <div class="stat-item"><strong>{{ stats.rated }}</strong><span>已评价</span></div>
      <div class="stat-item"><strong>{{ stats.usefulRate }}%</strong><span>好评率</span></div>
      <div class="stat-item"><strong>{{ stats.avgFacts }}</strong><span>平均事实</span></div>
      <div v-if="stats.topSeeds.length" class="seed-strip">
        高频种子：
        <span v-for="seed in stats.topSeeds" :key="seed" class="tag">{{ seed }}</span>
      </div>
    </div>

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
            <div class="feedback">
              <span>这条依据有用吗？</span>
              <button
                :class="['btn', 'btn-sm', { 'btn-primary': detail.summary.useful === true }]"
                @click="rate(true)"
              >
                有用
              </button>
              <button
                :class="['btn', 'btn-sm', { 'btn-primary': detail.summary.useful === false }]"
                @click="rate(false)"
              >
                无用
              </button>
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
import { useRoute } from 'vue-router'
import {
  ontologyApi,
  type OntologyTrace,
  type OntologyTraceDetail,
  type OntologyTraceStats
} from '@/api/ontology'
import GraphCanvas from './GraphCanvas.vue'

const props = defineProps<{ spaceId: string }>()
const route = useRoute()

const traces = ref<OntologyTrace[]>([])
const detail = ref<OntologyTraceDetail | null>(null)
const stats = ref<OntologyTraceStats | null>(null)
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
    const [list, statistics] = await Promise.all([
      ontologyApi.traces(props.spaceId, 50),
      ontologyApi.traceStats(props.spaceId)
    ])
    traces.value = list
    stats.value = statistics
    if (selectedId.value && !traces.value.some((item) => item.id === selectedId.value)) {
      selectedId.value = ''
      detail.value = null
    }
    if (!selectedId.value && traces.value.length) {
      // 从聊天消息跳转过来时优先选中指定轨迹
      const target = typeof route.query.trace === 'string' ? route.query.trace : ''
      const preferred = traces.value.find((item) => item.id === target) || traces.value[0]
      await openTrace(preferred.id)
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

async function rate(useful: boolean) {
  if (!detail.value) {
    return
  }
  const traceId = detail.value.summary.id
  try {
    const updated = await ontologyApi.traceFeedback(traceId, { useful })
    detail.value = { ...detail.value, summary: updated }
    traces.value = traces.value.map((item) => (item.id === traceId ? updated : item))
    stats.value = await ontologyApi.traceStats(props.spaceId)
  } catch (e) {
    error.value = e instanceof Error ? e.message : '提交反馈失败'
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
.stat-strip {
  display: flex;
  align-items: center;
  gap: 18px;
  flex-wrap: wrap;
  padding: 12px 16px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
}

.stat-item {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.stat-item strong {
  font-size: 16px;
}

.stat-item span {
  font-size: 11.5px;
  color: var(--text-subtle);
}

.seed-strip {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  margin-left: auto;
  font-size: 11.5px;
  color: var(--text-subtle);
}

.feedback {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  color: var(--text-muted);
}
</style>
