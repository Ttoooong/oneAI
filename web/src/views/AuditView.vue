<template>
  <div>
    <h1 class="page-title">审计日志</h1>
    <p class="page-sub">密钥、模型配置、路由与网关调用的可追责记录，按租户隔离</p>

    <div v-if="error" class="alert alert-error">{{ error }}</div>

    <section class="card card-pad">
      <div class="toolbar">
        <input v-model="keyword" class="input" placeholder="按动作 / 资源 / 请求号过滤" />
        <label class="limit">
          条数
          <select v-model.number="limit" class="select" @change="load">
            <option :value="50">50</option>
            <option :value="100">100</option>
            <option :value="200">200</option>
          </select>
        </label>
      </div>

      <div class="table-scroll">
        <table v-if="filtered.length">
          <thead>
            <tr>
              <th>时间</th>
              <th>动作</th>
              <th>资源</th>
              <th>请求号</th>
              <th>详情</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in filtered" :key="item.id">
              <td class="muted nowrap">{{ formatTime(item.createdAt) }}</td>
              <td>
                <span class="tag" :class="tagClass(item.action)">{{ actionLabel(item.action) }}</span>
              </td>
              <td>
                <div>{{ item.resource }}</div>
                <small class="muted">{{ item.resourceId || '—' }}</small>
              </td>
              <td><code class="nowrap">{{ item.requestId || '—' }}</code></td>
              <td class="detail">{{ pretty(item.detail) }}</td>
            </tr>
          </tbody>
        </table>
        <div v-else class="empty">{{ loading ? '加载中...' : '暂无审计记录' }}</div>
      </div>
    </section>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ApiRequestError, get } from '@/api/client'
import type { AuditLogItem, AuditLogResponse } from '@/api/types'

const items = ref<AuditLogItem[]>([])
const keyword = ref('')
const limit = ref(100)
const error = ref('')
const loading = ref(false)

const filtered = computed(() => {
  const text = keyword.value.trim().toLowerCase()
  if (!text) {
    return items.value
  }
  return items.value.filter((item) =>
    [item.action, item.resource, item.resourceId, item.requestId, item.detail]
      .filter(Boolean)
      .some((value) => String(value).toLowerCase().includes(text))
  )
})

onMounted(load)

async function load() {
  loading.value = true
  error.value = ''
  try {
    const data = await get<AuditLogResponse>(`/audit?limit=${limit.value}`)
    items.value = data.items
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '加载审计日志失败'
  } finally {
    loading.value = false
  }
}

const LABELS: Record<string, string> = {
  'apikey.create': '创建密钥',
  'model.provider.create': '新增供应商',
  'model.provider.update': '更新供应商',
  'model.provider.delete': '删除供应商',
  'model.definition.create': '新增模型',
  'model.definition.delete': '删除模型',
  'model.route.create': '新增路由',
  'model.route.update': '更新路由',
  'model.route.delete': '删除路由',
  'gateway.chat': '网关对话',
  'gateway.embedding': '网关向量化'
}

function actionLabel(action: string) {
  return LABELS[action] || action
}

function tagClass(action: string) {
  if (action.startsWith('gateway')) {
    return 'tag-mcp'
  }
  if (action.endsWith('.delete')) {
    return 'tag-failed'
  }
  return 'tag-ready'
}

function pretty(detail: string | null) {
  if (!detail) {
    return '—'
  }
  try {
    return JSON.stringify(JSON.parse(detail))
  } catch {
    return detail
  }
}

function formatTime(value: string) {
  if (!value) {
    return '—'
  }
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '—' : date.toLocaleString('zh-CN')
}
</script>

<style scoped>
.toolbar {
  display: flex;
  gap: 12px;
  align-items: center;
  margin-bottom: 14px;
}

.limit {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  color: var(--text-muted);
  white-space: nowrap;
}

.limit .select {
  width: 90px;
}

.table-scroll {
  overflow-x: auto;
}

.nowrap {
  white-space: nowrap;
}

.muted {
  color: var(--text-muted);
}

.detail {
  max-width: 380px;
  word-break: break-all;
  font-size: 12px;
  color: var(--text-muted);
}

code {
  font-size: 12px;
  background: #f1f5fb;
  padding: 1px 6px;
  border-radius: 4px;
}
</style>
