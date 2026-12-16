<template>
  <div class="panel-wrap">
    <div v-if="error" class="alert-error">{{ error }}</div>

    <header class="panel-head">
      <div>
        <h2>{{ mode === 'review' ? '评审与运行' : '定义包' }}</h2>
        <p v-if="mode === 'review'">
          定义包是类型快照，评审通过后发布；右侧同时展示图谱引擎的运行状态。
        </p>
        <p v-else>把当前空间的类型与组打成快照，用于版本对比与发布。</p>
      </div>
      <div class="head-actions">
        <input v-model="draft.name" class="input search" placeholder="包名称" />
        <input v-model="draft.version" class="input search ver" placeholder="版本如 v1" />
        <button class="btn btn-primary btn-sm" :disabled="saving" @click="create">生成快照</button>
      </div>
    </header>

    <div v-if="mode === 'review'" class="engine-card">
      <div class="engine-row">
        <span class="engine-label">图查询引擎</span>
        <span class="engine-value mono">{{ engine }}</span>
        <span v-if="neo4jEnabled" class="tag tag-ready">Neo4j Cypher</span>
        <span v-else class="tag">关系型邻接表</span>
      </div>
      <p class="engine-hint">
        当前实例与关系持久化在关系库中，多跳查询由上述引擎执行。配置
        <code>ONEAI_GRAPH_ENGINE=neo4j</code> 可切换到 Cypher 变长路径。
      </p>
    </div>

    <div v-if="!packages.length" class="empty">还没有定义包。点击「生成快照」创建第一个。</div>

    <div v-else class="pkg-list">
      <div v-for="item in packages" :key="item.id" class="pkg-row">
        <div class="pkg-main">
          <strong>{{ item.name }}</strong>
          <span class="ver mono">{{ item.version }}</span>
          <span :class="['tag', statusClass(item.status)]">{{ statusText(item.status) }}</span>
        </div>
        <span class="pkg-meta">{{ item.typeCount }} 类型 · {{ item.groupCount }} 组</span>
        <span class="pkg-time">{{ formatTime(item.createdAt) }}</span>
        <div class="pkg-actions">
          <button v-if="item.status !== 'PUBLISHED'" class="btn btn-sm" @click="publish(item)">发布</button>
          <button class="btn btn-sm btn-danger" @click="remove(item)">删除</button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { ontologyApi, type OntologyPackage } from '@/api/ontology'

const props = defineProps<{ spaceId: string; mode: 'package' | 'review' }>()

const packages = ref<OntologyPackage[]>([])
const error = ref('')
const saving = ref(false)
const engine = ref('-')
const neo4jEnabled = ref(false)
const draft = ref({ name: '', version: 'v1' })

onMounted(load)
watch(() => props.spaceId, load)

async function load() {
  if (!props.spaceId) {
    return
  }
  error.value = ''
  try {
    packages.value = await ontologyApi.packages(props.spaceId)
    const info = await ontologyApi.engine(props.spaceId)
    engine.value = info.engine
    neo4jEnabled.value = info.neo4jEnabled
  } catch (e) {
    error.value = e instanceof Error ? e.message : '加载失败'
  }
}

async function create() {
  const name = draft.value.name.trim()
  if (!name) {
    error.value = '包名称不能为空'
    return
  }
  saving.value = true
  error.value = ''
  try {
    await ontologyApi.createPackage(props.spaceId, {
      name,
      version: draft.value.version.trim() || 'v1'
    })
    draft.value = { name: '', version: 'v1' }
    await load()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '创建失败'
  } finally {
    saving.value = false
  }
}

async function publish(item: OntologyPackage) {
  try {
    await ontologyApi.publishPackage(item.id)
    await load()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '发布失败'
  }
}

async function remove(item: OntologyPackage) {
  if (!window.confirm(`删除定义包「${item.name}」？`)) {
    return
  }
  try {
    await ontologyApi.removePackage(item.id)
    await load()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '删除失败'
  }
}

function statusText(status: string) {
  switch (status) {
    case 'PUBLISHED':
      return '已发布'
    case 'REVIEW':
      return '评审中'
    case 'REJECTED':
      return '已驳回'
    default:
      return '草稿'
  }
}

function statusClass(status: string) {
  if (status === 'PUBLISHED') {
    return 'tag-ready'
  }
  if (status === 'REJECTED') {
    return 'tag-failed'
  }
  return 'tag-processing'
}

function formatTime(value: string) {
  if (!value) {
    return ''
  }
  const date = new Date(value)
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}`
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
  max-width: 560px;
}

.head-actions {
  display: flex;
  gap: 8px;
}

.search {
  width: 160px;
  height: 30px;
  font-size: 13px;
}

.ver {
  width: 90px;
}

.engine-card {
  padding: 14px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
}

.engine-row {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 13px;
}

.engine-label {
  color: var(--text-muted);
}

.engine-value {
  font-weight: 600;
}

.engine-hint {
  margin: 8px 0 0;
  font-size: 12px;
  color: var(--text-subtle);
  line-height: 1.6;
}

.engine-hint code {
  padding: 1px 5px;
  border-radius: 4px;
  background: var(--surface-muted);
  font-size: 11.5px;
}

.mono {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
}

.pkg-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.pkg-row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px 14px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
}

.pkg-main {
  display: flex;
  align-items: center;
  gap: 8px;
  flex: 1;
  min-width: 0;
}

.pkg-main strong {
  font-size: 14px;
}

.ver {
  font-size: 11.5px;
  color: var(--text-subtle);
}

.pkg-meta {
  font-size: 12px;
  color: var(--text-muted);
}

.pkg-time {
  font-size: 11.5px;
  color: var(--text-subtle);
  font-variant-numeric: tabular-nums;
}

.pkg-actions {
  display: flex;
  gap: 6px;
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
</style>
