<template>
  <div class="panel-wrap">
    <header class="panel-head">
      <div>
        <h2>开放</h2>
        <p>本体的外部接入方式：REST 接口与 OpenAI 兼容端点都可引用本体检索。</p>
      </div>
    </header>

    <div class="card">
      <div class="card-head">
        <h3>图查询引擎</h3>
        <span :class="['tag', neo4jEnabled ? 'tag-ready' : '']">{{ engine }}</span>
      </div>
      <p class="hint">
        关系型引擎用邻接表逐跳遍历，零外部依赖；Neo4j 引擎用 Cypher 变长路径，
        适合大规模多跳。切换只改配置，业务代码不变。
      </p>
    </div>

    <div class="card">
      <h3>接口清单</h3>
      <div class="endpoint-list">
        <div v-for="item in endpoints" :key="item.path" class="endpoint">
          <span class="method" :class="item.method.toLowerCase()">{{ item.method }}</span>
          <code class="path">{{ item.path }}</code>
          <span class="desc">{{ item.desc }}</span>
        </div>
      </div>
    </div>

    <div class="card">
      <h3>调用示例</h3>
      <pre class="code-block">{{ sample }}</pre>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { ontologyApi } from '@/api/ontology'

const props = defineProps<{ spaceId: string }>()

const engine = ref('-')
const neo4jEnabled = ref(false)

const endpoints = [
  { method: 'GET', path: '/api/v1/ontology/spaces/{spaceId}/search?q=', desc: '本体搜索：命中类型与实例' },
  { method: 'POST', path: '/api/v1/ontology/spaces/{spaceId}/graph/expand', desc: '图扩展：从种子实例取 N 跳邻域' },
  { method: 'GET', path: '/api/v1/ontology/spaces/{spaceId}/instances', desc: '实例列表，可按 typeId 过滤' },
  { method: 'POST', path: '/api/v1/ontology/spaces/{spaceId}/instances', desc: '写入对象实例' },
  { method: 'POST', path: '/api/v1/ontology/spaces/{spaceId}/edges', desc: '写入关系实例' },
  { method: 'POST', path: '/api/v1/ontology/mappings/{mappingId}/run', desc: '执行抽取，把知识库文本灌进图谱' }
]

const sample = ref('')

onMounted(load)
watch(() => props.spaceId, load)

async function load() {
  if (!props.spaceId) {
    return
  }
  try {
    const info = await ontologyApi.engine(props.spaceId)
    engine.value = info.engine
    neo4jEnabled.value = info.neo4jEnabled
    sample.value = `curl -X POST http://localhost:8080/api/v1/ontology/spaces/${props.spaceId}/graph/expand \\
  -H "Authorization: Bearer $TOKEN" \\
  -H "Content-Type: application/json" \\
  -d '{"seedIds":["<instanceId>"],"maxHops":2,"nodeLimit":50}'`
  } catch {
    engine.value = '-'
  }
}
</script>

<style scoped>
.panel-wrap {
  display: flex;
  flex-direction: column;
  gap: 16px;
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

.card {
  padding: 16px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
}

.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 8px;
}

.card h3 {
  margin: 0 0 10px;
  font-size: 14px;
  font-weight: 600;
}

.card-head h3 {
  margin: 0;
}

.hint {
  margin: 0;
  font-size: 12.5px;
  color: var(--text-muted);
  line-height: 1.7;
}

.endpoint-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.endpoint {
  display: grid;
  grid-template-columns: 52px minmax(0, 1fr) 220px;
  align-items: center;
  gap: 10px;
  padding: 6px 0;
  border-top: 1px solid var(--border);
  font-size: 12.5px;
}

.endpoint:first-child {
  border-top: none;
}

.method {
  padding: 2px 6px;
  border-radius: 5px;
  font-size: 10px;
  font-weight: 600;
  text-align: center;
  background: var(--surface-muted);
  color: var(--text-muted);
}

.method.get {
  background: var(--info-soft);
  color: var(--info-text);
}

.method.post {
  background: var(--success-soft);
  color: var(--success-text);
}

.path {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 11.5px;
  color: var(--text);
  overflow: hidden;
  text-overflow: ellipsis;
}

.desc {
  font-size: 12px;
  color: var(--text-subtle);
}

.code-block {
  margin: 0;
  padding: 12px;
  border-radius: var(--radius-sm);
  background: var(--code-bg);
  color: var(--code-text);
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 11.5px;
  line-height: 1.6;
  overflow-x: auto;
}
</style>
