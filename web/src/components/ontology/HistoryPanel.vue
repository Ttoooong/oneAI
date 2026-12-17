<template>
  <div class="panel-wrap">
    <div v-if="error" class="alert-error">{{ error }}</div>

    <header class="panel-head">
      <div>
        <h2>变更轨迹</h2>
        <p>类型、类型组、实例与关系的每次写入都留快照，可回滚到任意一次变更前。</p>
      </div>
      <button class="btn btn-sm" @click="load">刷新</button>
    </header>

    <div v-if="!items.length" class="empty">还没有变更记录。</div>

    <div v-else class="timeline">
      <div v-for="item in items" :key="item.id" class="event">
        <span class="dot" :class="`act-${item.action.toLowerCase()}`" />
        <div class="event-body">
          <div class="event-head">
            <span class="action">{{ actionText(item.action) }}</span>
            <span class="target">{{ item.targetName || item.targetId || '-' }}</span>
            <span class="kind">{{ kindText(item.targetKind) }}</span>
            <span class="time">{{ formatTime(item.createdAt) }}</span>
          </div>
          <div v-if="summary(item)" class="event-detail">{{ summary(item) }}</div>
          <div v-if="canRestore(item)" class="event-actions">
            <button class="btn btn-sm" @click="restore(item)">回滚到此</button>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { ontologyApi, type OntologyHistory } from '@/api/ontology'

const props = defineProps<{ spaceId: string }>()

const items = ref<OntologyHistory[]>([])
const error = ref('')

onMounted(load)
watch(() => props.spaceId, load)

async function load() {
  if (!props.spaceId) {
    return
  }
  error.value = ''
  try {
    items.value = await ontologyApi.history(props.spaceId, 100)
  } catch (e) {
    error.value = e instanceof Error ? e.message : '加载失败'
  }
}

function canRestore(item: OntologyHistory) {
  const { targetKind, action } = item
  if (targetKind === 'TYPE') {
    return action === 'UPDATE' || action === 'DELETE'
  }
  if (targetKind === 'INSTANCE') {
    return action === 'CREATE' || action === 'UPDATE' || action === 'DELETE'
  }
  if (targetKind === 'EDGE') {
    return action === 'CREATE' || action === 'DELETE'
  }
  if (targetKind === 'GROUP') {
    return action === 'UPDATE' || action === 'DELETE'
  }
  return false
}

async function restore(item: OntologyHistory) {
  if (!window.confirm(`回滚「${item.targetName || item.targetId}」的这次${actionText(item.action)}？`)) {
    return
  }
  error.value = ''
  try {
    const result = await ontologyApi.restoreHistory(item.id)
    window.alert(result.message)
    await load()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '回滚失败'
  }
}

function actionText(action: string) {
  switch (action) {
    case 'CREATE':
      return '新建'
    case 'UPDATE':
      return '更新'
    case 'DELETE':
      return '删除'
    case 'PUBLISH':
      return '发布'
    case 'RESTORE':
      return '回滚'
    case 'CLEANUP':
      return '清理'
    default:
      return action
  }
}

function kindText(kind: string) {
  switch (kind) {
    case 'TYPE':
      return '类型'
    case 'GROUP':
      return '类型组'
    case 'INSTANCE':
      return '实例'
    case 'EDGE':
      return '关系'
    case 'MAPPING':
      return '映射'
    case 'PACKAGE':
      return '定义包'
    case 'SPACE':
      return '空间'
    default:
      return kind
  }
}

function summary(item: OntologyHistory) {
  const after = item.after || {}
  const before = item.before || {}
  const keys = new Set([...Object.keys(after), ...Object.keys(before)])
  const changed: string[] = []
  keys.forEach((key) => {
    const a = JSON.stringify((after as Record<string, unknown>)[key] ?? null)
    const b = JSON.stringify((before as Record<string, unknown>)[key] ?? null)
    if (a !== b && key !== 'updatedAt') {
      changed.push(key)
    }
  })
  return changed.length ? `变更字段：${changed.slice(0, 6).join('、')}` : ''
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

.timeline {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 8px 0;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
}

.event {
  display: grid;
  grid-template-columns: 28px minmax(0, 1fr);
  gap: 8px;
  padding: 8px 14px;
}

.dot {
  width: 8px;
  height: 8px;
  margin: 6px auto 0;
  border-radius: 50%;
  background: var(--text-subtle);
}

.act-create { background: var(--success); }
.act-update { background: var(--info); }
.act-delete { background: var(--danger); }
.act-publish { background: var(--primary); }
.act-cleanup { background: var(--warning); }

.event-head {
  display: flex;
  align-items: baseline;
  gap: 8px;
  flex-wrap: wrap;
  font-size: 13px;
}

.action {
  font-weight: 500;
}

.target {
  color: var(--text);
}

.kind {
  padding: 1px 6px;
  border-radius: 5px;
  background: var(--surface-muted);
  font-size: 10.5px;
  color: var(--text-muted);
}

.time {
  margin-left: auto;
  font-size: 11.5px;
  color: var(--text-subtle);
  font-variant-numeric: tabular-nums;
}

.event-detail {
  margin-top: 2px;
  font-size: 11.5px;
  color: var(--text-subtle);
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
.event-actions {
  margin-top: 6px;
}
</style>
