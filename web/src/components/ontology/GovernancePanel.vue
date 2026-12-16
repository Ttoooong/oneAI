<template>
  <div class="panel-wrap">
    <div v-if="error" class="alert-error">{{ error }}</div>

    <header class="panel-head">
      <div>
        <h2>{{ title }}</h2>
        <p>{{ hint }}</p>
      </div>
      <div class="head-actions">
        <button v-if="mode !== 'CLEANUP'" class="btn btn-sm" :disabled="loading" @click="analyze">
          {{ loading ? '扫描中…' : '重新扫描' }}
        </button>
        <button v-if="mode === 'CLEANUP'" class="btn btn-primary btn-sm" :disabled="loading" @click="doCleanup">
          {{ loading ? '清理中…' : '执行清理' }}
        </button>
      </div>
    </header>

    <div v-if="mode === 'CLEANUP'" class="cleanup-card">
      <p class="cleanup-desc">清理会删除没有任何关系的孤立实例、指向已删除实例的悬空边，并把未解决的问题项归档。</p>
      <div v-if="cleanupResult" class="cleanup-result">
        已删除实例 {{ cleanupResult.removedInstances }} 个 · 悬空边 {{ cleanupResult.removedEdges }} 条 ·
        归档问题 {{ cleanupResult.resolvedIssues }} 项
      </div>
    </div>

    <div v-if="mode !== 'CLEANUP'">
      <div v-if="!issues.length" class="empty">
        {{ mode === 'GAP' ? '没有发现本体缺口。' : '没有发现健康问题。' }}
      </div>

      <div v-else class="issue-list">
        <div v-for="item in issues" :key="item.id" class="issue-row">
          <span :class="['sev', `sev-${item.severity.toLowerCase()}`]">{{ severityText(item.severity) }}</span>
          <div class="issue-body">
            <div class="issue-msg">{{ item.message }}</div>
            <div class="issue-meta">
              <code>{{ item.code }}</code>
              <span v-if="item.targetKind">{{ targetText(item.targetKind) }}</span>
            </div>
          </div>
          <div class="issue-actions">
            <button class="btn btn-sm" @click="setStatus(item, 'RESOLVED')">已处理</button>
            <button class="btn btn-sm" @click="setStatus(item, 'IGNORED')">忽略</button>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { ontologyApi, type OntologyIssue } from '@/api/ontology'

const props = defineProps<{ spaceId: string; mode: 'GAP' | 'HEALTH' | 'CLEANUP' }>()
const emit = defineEmits<{ changed: [] }>()

const issues = ref<OntologyIssue[]>([])
const error = ref('')
const loading = ref(false)
const cleanupResult = ref<{ removedInstances: number; removedEdges: number; resolvedIssues: number } | null>(null)

const title = computed(() => {
  if (props.mode === 'GAP') {
    return '本体缺口'
  }
  if (props.mode === 'HEALTH') {
    return '健康问题'
  }
  return '清理'
})

const hint = computed(() => {
  if (props.mode === 'GAP') {
    return '建了类型但没有实例、建了关系但没有连线，检索都会落空。这里列出覆盖度缺口。'
  }
  if (props.mode === 'HEALTH') {
    return '孤立实例、悬空边、缺描述的属性等结构性问题，会直接影响检索与推理质量。'
  }
  return '清理孤立数据，让图谱保持可推理的连通状态。'
})

onMounted(load)
watch(() => [props.spaceId, props.mode], load)

async function load() {
  if (!props.spaceId || props.mode === 'CLEANUP') {
    return
  }
  error.value = ''
  try {
    issues.value = await ontologyApi.issues(props.spaceId, props.mode)
  } catch (e) {
    error.value = e instanceof Error ? e.message : '加载失败'
  }
}

async function analyze() {
  loading.value = true
  error.value = ''
  try {
    issues.value = await ontologyApi.analyze(props.spaceId)
    if (props.mode === 'GAP') {
      issues.value = issues.value.filter((item) => item.kind === 'GAP')
    } else {
      issues.value = issues.value.filter((item) => item.kind === 'HEALTH')
    }
    emit('changed')
  } catch (e) {
    error.value = e instanceof Error ? e.message : '扫描失败'
  } finally {
    loading.value = false
  }
}

async function setStatus(item: OntologyIssue, status: string) {
  try {
    await ontologyApi.updateIssue(item.id, status)
    issues.value = issues.value.filter((row) => row.id !== item.id)
    emit('changed')
  } catch (e) {
    error.value = e instanceof Error ? e.message : '更新失败'
  }
}

async function doCleanup() {
  loading.value = true
  error.value = ''
  try {
    cleanupResult.value = await ontologyApi.cleanup(props.spaceId)
    emit('changed')
  } catch (e) {
    error.value = e instanceof Error ? e.message : '清理失败'
  } finally {
    loading.value = false
  }
}

function severityText(severity: string) {
  switch (severity) {
    case 'ERROR':
      return '错误'
    case 'WARN':
      return '警告'
    default:
      return '提示'
  }
}

function targetText(kind: string) {
  switch (kind) {
    case 'TYPE':
      return '类型'
    case 'INSTANCE':
      return '实例'
    case 'EDGE':
      return '关系'
    default:
      return kind
  }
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
  max-width: 620px;
  font-size: 12.5px;
  color: var(--text-muted);
  line-height: 1.6;
}

.head-actions {
  display: flex;
  gap: 8px;
}

.cleanup-card {
  padding: 16px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
}

.cleanup-desc {
  margin: 0;
  font-size: 13px;
  color: var(--text-muted);
  line-height: 1.7;
}

.cleanup-result {
  margin-top: 12px;
  padding: 12px;
  border-radius: var(--radius-sm);
  background: var(--success-soft);
  color: var(--success-text);
  font-size: 13px;
}

.issue-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.issue-row {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 12px 14px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
}

.sev {
  flex-shrink: 0;
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 500;
}

.sev-error {
  background: var(--danger-soft);
  color: var(--danger-text);
}

.sev-warn {
  background: var(--warning-soft);
  color: var(--warning-text);
}

.sev-info {
  background: var(--info-soft);
  color: var(--info-text);
}

.issue-body {
  flex: 1;
  min-width: 0;
}

.issue-msg {
  font-size: 13px;
  line-height: 1.6;
}

.issue-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 4px;
  font-size: 11px;
  color: var(--text-subtle);
}

.issue-meta code {
  padding: 1px 5px;
  border-radius: 4px;
  background: var(--surface-muted);
  font-size: 10.5px;
}

.issue-actions {
  display: flex;
  gap: 6px;
  flex-shrink: 0;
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
