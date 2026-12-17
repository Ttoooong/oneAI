<template>
  <div class="panel-wrap">
    <header class="panel-head">
      <div>
        <h2>问图台</h2>
        <p>用一句自然语言问图，或按语义找事实。生成的 Cypher 会先过只读校验再执行。</p>
      </div>
      <div class="head-actions">
        <button class="btn btn-sm" :disabled="!spaceId" @click="loadSchema">查看 schema</button>
      </div>
    </header>

    <div v-if="error" class="alert-error">{{ error }}</div>

    <section class="block">
      <div class="block-head">
        <h3>自然语言问图（Text2Cypher）</h3>
        <span v-if="engine" class="tag">{{ engine === 'neo4j' ? 'Neo4j 引擎' : '关系型引擎' }}</span>
      </div>
      <div class="ask-row">
        <input
          v-model="question"
          class="input"
          placeholder="例如：哪些实例的标题包含「泵」？"
          @keyup.enter="ask"
        />
        <input v-model.number="limit" type="number" class="input limit" placeholder="50" />
        <button class="btn btn-primary" :disabled="asking || !question.trim()" @click="ask">
          {{ asking ? '查询中…' : '生成并执行' }}
        </button>
      </div>
      <p class="hint">
        只允许 MATCH / WHERE / RETURN 结构的只读查询；写操作与跨租户访问会被拒绝。
      </p>

      <div v-if="answer" class="answer">
        <div v-for="warning in answer.warnings" :key="warning" class="warn-line">{{ warning }}</div>
        <div class="cypher-box">
          <div class="cypher-head">
            <span>生成语句</span>
            <span class="cost">{{ answer.count }} 行 · {{ answer.elapsedMs }}ms</span>
          </div>
          <pre class="cypher">{{ answer.cypher }}</pre>
        </div>
        <div v-if="answer.rows.length" class="table-wrap">
          <table class="result-table">
            <thead>
              <tr>
                <th v-for="column in columns" :key="column">{{ column }}</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="(row, index) in answer.rows" :key="index">
                <td v-for="column in columns" :key="column">{{ formatCell(row[column]) }}</td>
              </tr>
            </tbody>
          </table>
        </div>
        <div v-else class="empty-line">没有查询到结果。</div>
      </div>
    </section>

    <section class="block">
      <div class="block-head">
        <h3>实体级语义检索</h3>
        <span class="tag">按向量相似度</span>
      </div>
      <div class="ask-row">
        <input
          v-model="vectorQuery"
          class="input"
          placeholder="例如：漏油的减速机"
          @keyup.enter="searchVector"
        />
        <select v-model="typeFilter" class="select type-filter">
          <option value="">全部对象类型</option>
          <option v-for="type in objectTypes" :key="type.id" :value="type.id">{{ type.displayName }}</option>
        </select>
        <button class="btn btn-primary" :disabled="searching || !vectorQuery.trim()" @click="searchVector">
          {{ searching ? '检索中…' : '语义检索' }}
        </button>
      </div>
      <p class="hint">
        与关键词检索互补：标题写「渗油」也能被「漏油」召回。首次检索会按当前实例建索引。
      </p>

      <div v-if="vectorResult" class="vector-result">
        <div class="result-meta">
          命中 {{ vectorResult.total }} 个 · 已索引 {{ vectorResult.indexed }} 个实例
        </div>
        <div v-if="!vectorResult.hits.length" class="empty-line">没有语义相近的实例。</div>
        <ul v-else class="hit-list">
          <li v-for="hit in vectorResult.hits" :key="hit.instanceId" class="hit-item">
            <div class="hit-main">
              <strong>{{ hit.title }}</strong>
              <span class="tag">{{ hit.typeDisplayName || hit.typeApiName }}</span>
              <span class="api-name">{{ hit.businessKey }}</span>
            </div>
            <div class="hit-score">
              <span class="score-bar"><i :style="{ width: `${Math.max(4, hit.score * 100)}%` }" /></span>
              <em>{{ hit.score.toFixed(3) }}</em>
            </div>
          </li>
        </ul>
      </div>
    </section>

    <div v-if="schemaDialog" class="modal-mask" @click.self="schemaDialog = false">
      <div class="modal">
        <h3>Cypher 可用 Schema</h3>
        <pre class="schema-text">{{ schemaText }}</pre>
        <div class="modal-actions">
          <button class="btn" @click="schemaDialog = false">关闭</button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import {
  ontologyApi,
  type CypherResponse,
  type EntityVectorResponse,
  type OntologyType
} from '@/api/ontology'

const props = defineProps<{ spaceId: string }>()

const question = ref('')
const limit = ref(50)
const asking = ref(false)
const answer = ref<CypherResponse | null>(null)
const engine = ref('')

const vectorQuery = ref('')
const searching = ref(false)
const vectorResult = ref<EntityVectorResponse | null>(null)
const typeFilter = ref('')
const objectTypes = ref<OntologyType[]>([])

const schemaDialog = ref(false)
const schemaText = ref('')
const error = ref('')

const columns = computed(() => (answer.value?.rows.length ? Object.keys(answer.value.rows[0]) : []))

onMounted(load)
watch(() => props.spaceId, load)

async function load() {
  error.value = ''
  answer.value = null
  vectorResult.value = null
  if (!props.spaceId) {
    return
  }
  try {
    objectTypes.value = await ontologyApi.types(props.spaceId, 'OBJECT')
    const info = await ontologyApi.cypherSchema(props.spaceId)
    engine.value = info.engine
  } catch (e) {
    error.value = e instanceof Error ? e.message : '加载失败'
  }
}

async function ask() {
  if (!props.spaceId || !question.value.trim()) {
    return
  }
  asking.value = true
  error.value = ''
  try {
    answer.value = await ontologyApi.cypher(props.spaceId, {
      question: question.value.trim(),
      limit: limit.value || 50
    })
  } catch (e) {
    error.value = e instanceof Error ? e.message : '查询失败'
    answer.value = null
  } finally {
    asking.value = false
  }
}

async function searchVector() {
  if (!props.spaceId || !vectorQuery.value.trim()) {
    return
  }
  searching.value = true
  error.value = ''
  try {
    vectorResult.value = await ontologyApi.vectorSearch(
      props.spaceId,
      vectorQuery.value.trim(),
      typeFilter.value || undefined,
      10
    )
  } catch (e) {
    error.value = e instanceof Error ? e.message : '检索失败'
    vectorResult.value = null
  } finally {
    searching.value = false
  }
}

async function loadSchema() {
  if (!props.spaceId) {
    return
  }
  try {
    const info = await ontologyApi.cypherSchema(props.spaceId)
    engine.value = info.engine
    schemaText.value = `当前引擎：${info.engine}\n\n${info.schema}`
    schemaDialog.value = true
  } catch (e) {
    error.value = e instanceof Error ? e.message : '读取 schema 失败'
  }
}

function formatCell(value: unknown) {
  if (value === null || value === undefined) {
    return '—'
  }
  if (typeof value === 'object') {
    return JSON.stringify(value)
  }
  return String(value)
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

.block {
  padding: 16px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
}

.block-head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
}

.block-head h3 {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
}

.ask-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.ask-row .input {
  flex: 1;
}

.limit {
  width: 90px;
  flex: none;
}

.type-filter {
  width: 160px;
  flex: none;
  height: 34px;
}

.hint {
  margin: 8px 0 0;
  font-size: 11.5px;
  color: var(--text-subtle);
}

.answer {
  margin-top: 14px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.warn-line {
  padding: 8px 10px;
  border-radius: var(--radius-sm);
  background: var(--warning-soft, var(--surface-muted));
  color: var(--warning-text, var(--text-muted));
  font-size: 12px;
}

.cypher-box {
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
  overflow: hidden;
}

.cypher-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 12px;
  background: var(--surface-muted);
  font-size: 12px;
  color: var(--text-muted);
}

.cost {
  font-size: 11.5px;
  color: var(--text-subtle);
}

.cypher {
  margin: 0;
  padding: 12px;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 12px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-word;
  color: var(--text);
}

.table-wrap {
  overflow: auto;
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
}

.result-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 12.5px;
}

.result-table th,
.result-table td {
  padding: 8px 12px;
  text-align: left;
  border-bottom: 1px solid var(--border);
  white-space: nowrap;
}

.result-table th {
  background: var(--surface-muted);
  font-weight: 500;
  color: var(--text-muted);
}

.empty-line {
  padding: 16px;
  text-align: center;
  font-size: 12.5px;
  color: var(--text-subtle);
}

.vector-result {
  margin-top: 14px;
}

.result-meta {
  margin-bottom: 8px;
  font-size: 12px;
  color: var(--text-muted);
}

.hit-list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.hit-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 12px;
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
}

.hit-main {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.api-name {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 11px;
  color: var(--text-subtle);
}

.hit-score {
  display: flex;
  align-items: center;
  gap: 8px;
  flex: none;
}

.score-bar {
  display: block;
  width: 90px;
  height: 6px;
  border-radius: 999px;
  background: var(--surface-sunken);
  overflow: hidden;
}

.score-bar i {
  display: block;
  height: 100%;
  background: var(--primary);
}

.hit-score em {
  font-style: normal;
  font-size: 11.5px;
  color: var(--text-muted);
}

.schema-text {
  max-height: 50vh;
  overflow: auto;
  margin: 0;
  padding: 12px;
  border-radius: var(--radius-sm);
  background: var(--surface-muted);
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 12px;
  line-height: 1.6;
  white-space: pre-wrap;
}
</style>
