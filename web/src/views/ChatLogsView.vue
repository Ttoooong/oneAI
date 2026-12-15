<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">对话日志</h1>
        <p class="page-sub">查看应用与分享页的真实问答记录，点赞/点踩用于评估回答质量。</p>
      </div>
      <div class="row">
        <select v-model="appId" class="input" style="max-width: 220px" @change="load">
          <option value="">全部应用</option>
          <option v-for="app in apps" :key="app.id" :value="app.id">{{ app.name }}</option>
        </select>
      </div>
    </div>

    <div v-if="error" class="alert alert-error">{{ error }}</div>

    <section class="stats">
      <div class="stat card card-pad">
        <span class="stat-label">总对话</span>
        <span class="stat-value">{{ stats.total }}</span>
      </div>
      <div class="stat card card-pad">
        <span class="stat-label">👍 有帮助</span>
        <span class="stat-value up">{{ stats.up }}</span>
      </div>
      <div class="stat card card-pad">
        <span class="stat-label">👎 需改进</span>
        <span class="stat-value down">{{ stats.down }}</span>
      </div>
      <div class="stat card card-pad">
        <span class="stat-label">好评率</span>
        <span class="stat-value">{{ rate }}</span>
      </div>
    </section>

    <section class="card card-pad">
      <div class="filter-row">
        <button
          v-for="option in filters"
          :key="String(option.value)"
          :class="['btn btn-sm', feedback === option.value ? 'btn-primary' : '']"
          @click="setFilter(option.value)"
        >{{ option.label }}</button>
        <span class="space" />
        <span class="muted">最近 {{ logs.length }} 条</span>
      </div>

      <div v-if="loading" class="empty"><span class="spinner" /> 加载中…</div>
      <div v-else-if="!logs.length" class="empty">还没有对话记录，去应用或分享页聊一次试试。</div>

      <div v-for="log in logs" :key="log.id" class="log-item">
        <div class="log-head">
          <span class="tag">{{ sourceLabel(log.source) }}</span>
          <span class="question">{{ log.question }}</span>
          <span class="space" />
          <span class="muted">{{ formatTime(log.createdAt) }}</span>
          <button :class="['btn btn-sm', log.feedback === 1 ? 'active' : '']" @click="feedbackOn(log, 1)">👍</button>
          <button :class="['btn btn-sm', log.feedback === -1 ? 'active' : '']" @click="feedbackOn(log, -1)">👎</button>
        </div>
        <details>
          <summary class="answer-preview">{{ preview(log.answer) }}</summary>
          <div class="answer">{{ log.answer }}</div>
          <div class="meta muted">
            输入 {{ log.promptTokens }} tokens · 输出 {{ log.completionTokens }} tokens
            <span v-if="log.feedbackNote"> · 备注：{{ log.feedbackNote }}</span>
          </div>
        </details>
      </div>
    </section>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ApiRequestError, get, post } from '@/api/client'
import type { ChatLog, ChatLogStats, StudioApp } from '@/api/types'

const apps = ref<StudioApp[]>([])
const logs = ref<ChatLog[]>([])
const stats = ref<ChatLogStats>({ total: 0, up: 0, down: 0 })
const appId = ref('')
const feedback = ref<number | null>(null)
const loading = ref(true)
const error = ref('')

const filters = [
  { label: '全部', value: null },
  { label: '👍 有帮助', value: 1 },
  { label: '👎 需改进', value: -1 },
  { label: '未反馈', value: 0 }
]

const rate = computed(() => {
  const rated = stats.value.up + stats.value.down
  return rated ? `${Math.round((stats.value.up / rated) * 100)}%` : '—'
})

onMounted(async () => {
  try {
    apps.value = await get<StudioApp[]>('/studio/apps')
  } catch {
    apps.value = []
  }
  await load()
})

async function load() {
  loading.value = true
  error.value = ''
  try {
    const query = new URLSearchParams({ limit: '100' })
    if (appId.value) {
      query.set('appId', appId.value)
    }
    if (feedback.value !== null) {
      query.set('feedback', String(feedback.value))
    }
    const statsQuery = appId.value ? `?appId=${appId.value}` : ''
    const [logList, statsData] = await Promise.all([
      get<ChatLog[]>(`/chat/logs?${query.toString()}`),
      get<ChatLogStats>(`/chat/logs/stats${statsQuery}`)
    ])
    logs.value = logList
    stats.value = statsData
  } catch (err) {
    error.value = err instanceof ApiRequestError ? err.message : '加载对话日志失败'
  } finally {
    loading.value = false
  }
}

function setFilter(value: number | null) {
  feedback.value = value
  load()
}

async function feedbackOn(log: ChatLog, value: number) {
  try {
    const next = log.feedback === value ? 0 : value
    const updated = await post<ChatLog>(`/chat/logs/${log.id}/feedback`, { value: next })
    logs.value = logs.value.map((item) => (item.id === updated.id ? updated : item))
    const statsQuery = appId.value ? `?appId=${appId.value}` : ''
    stats.value = await get<ChatLogStats>(`/chat/logs/stats${statsQuery}`)
  } catch (err) {
    error.value = (err as Error).message
  }
}

function sourceLabel(source: string) {
  const labels: Record<string, string> = { CONSOLE: '控制台', SHARE: '分享页', KB: '知识库对话' }
  return labels[source] || source
}

function preview(value: string) {
  if (!value) {
    return '（空回答）'
  }
  return value.length > 90 ? `${value.slice(0, 90)}…` : value
}

function formatTime(value: string) {
  return value ? new Date(value).toLocaleString('zh-CN', { hour12: false }) : '-'
}
</script>

<style scoped>
.stats {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 12px;
  margin-bottom: 16px;
}

.stat {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.stat-label {
  font-size: 12px;
  color: var(--text-muted);
}

.stat-value {
  font-size: 24px;
  font-weight: 600;
}

.stat-value.up {
  color: #15803d;
}

.stat-value.down {
  color: #b91c1c;
}

.filter-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 14px;
}

.log-item {
  border: 1px solid var(--border);
  border-radius: 10px;
  padding: 12px 14px;
  margin-bottom: 10px;
}

.log-head {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.question {
  font-weight: 500;
}

.answer-preview {
  margin-top: 8px;
  font-size: 13px;
  color: #475569;
  cursor: pointer;
}

.answer {
  margin-top: 8px;
  padding: 10px 12px;
  border-radius: 8px;
  background: #f7f9fc;
  white-space: pre-wrap;
  word-break: break-word;
  font-size: 13px;
}

.meta {
  margin-top: 8px;
  font-size: 12px;
}

.active {
  border-color: var(--primary);
  color: var(--primary);
}

@media (max-width: 860px) {
  .stats {
    grid-template-columns: repeat(2, 1fr);
  }
}
</style>
