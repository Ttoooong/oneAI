<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">工作台</h1>
        <p class="page-sub">
          欢迎回来，{{ auth.displayName || '开发者' }}。这里汇总了当前租户的全部平台资源。
        </p>
      </div>
      <div class="page-actions">
        <button class="btn btn-sm" :disabled="loading" @click="load">
          <span v-if="loading" class="spinner" />
          <span v-else>刷新</span>
        </button>
      </div>
    </div>

    <div v-if="error" class="alert alert-error">{{ error }}</div>

    <div v-if="overview" class="stat-grid">
      <div class="card stat stat-1">
        <div class="stat-value">{{ overview.knowledgeBases }}</div>
        <div class="stat-label">知识库 / {{ overview.documents }} 个文档</div>
      </div>
      <div class="card stat stat-2">
        <div class="stat-value">{{ overview.workflows }}</div>
        <div class="stat-label">工作流 / {{ overview.workflowRuns }} 次运行</div>
      </div>
      <div class="card stat stat-3">
        <div class="stat-value">{{ overview.agents }}</div>
        <div class="stat-label">Agent 应用</div>
      </div>
      <div class="card stat stat-4">
        <div class="stat-value">{{ overview.usage.totalTokens }}</div>
        <div class="stat-label">近 7 天 Token / {{ overview.usage.requestCount }} 次调用</div>
      </div>
    </div>

    <div v-if="metrics" class="section-title">本月用量与配额</div>
    <div v-if="metrics" class="metric-grid">
      <div class="card card-pad metric-card">
        <div class="row">
          <div class="stat-value">{{ metrics.tokensThisMonth }}</div>
          <span class="space" />
          <span class="tag" :class="quotaClass(quota?.usedTokens, quota?.monthlyTokens)">Token</span>
        </div>
        <div class="stat-label">本月消耗 / 配额 {{ quota?.monthlyTokens ?? '-' }}</div>
        <div class="bar"><span :style="{ width: percent(quota?.usedTokens, quota?.monthlyTokens) }"></span></div>
      </div>
      <div class="card card-pad metric-card">
        <div class="row">
          <div class="stat-value">{{ metrics.requestsThisMonth }}</div>
          <span class="space" />
          <span class="tag" :class="quotaClass(quota?.usedRequests, quota?.monthlyRequests)">请求</span>
        </div>
        <div class="stat-label">本月调用 / 配额 {{ quota?.monthlyRequests ?? '-' }}</div>
        <div class="bar"><span :style="{ width: percent(quota?.usedRequests, quota?.monthlyRequests) }"></span></div>
      </div>
      <div class="card card-pad metric-card">
        <div class="row">
          <div class="stat-value">{{ metrics.failedRuns }}</div>
          <span class="space" />
          <span class="tag" :class="metrics.failedRuns ? 'tag-failed' : 'tag-ready'">失败运行</span>
        </div>
        <div class="stat-label">共 {{ metrics.workflowRuns }} 次工作流运行</div>
      </div>
      <div class="card card-pad metric-card">
        <div class="row">
          <div class="stat-value">{{ metrics.chunks }}</div>
          <span class="space" />
          <span class="tag tag-flow">分块</span>
        </div>
        <div class="stat-label">{{ metrics.documents }} 个文档 · {{ metrics.chats }} 个会话</div>
      </div>
    </div>

    <div v-if="metrics && metrics.daily.length" class="card card-pad trend">
      <div class="row">
        <strong>用量趋势</strong>
        <span class="space" />
        <span class="muted">按天统计 token 消耗</span>
      </div>
      <div class="chart">
        <div v-for="point in metrics.daily" :key="point.date" class="bar-col" :title="`${point.date}：${point.tokens} tokens / ${point.requests} 次`">
          <div class="bar-fill" :style="{ height: barHeight(point.tokens) }"></div>
          <div class="bar-label">{{ point.date.slice(5) }}</div>
        </div>
      </div>
    </div>

    <h2 class="section-title">平台入口</h2>
    <div class="platform-grid">
      <RouterLink v-for="item in platforms" :key="item.to" :to="item.to" class="card link-card">
        <div class="title">{{ item.label }}</div>
        <div class="desc">{{ item.desc }}</div>
      </RouterLink>
    </div>

    <h2 class="section-title">最近编辑</h2>
    <div class="card table-scroll">
      <div v-if="!overview?.recentApps.length" class="empty">还没有应用，从上方平台入口创建一个。</div>
      <table v-else>
        <thead>
          <tr>
            <th>名称</th>
            <th>类型</th>
            <th>更新时间</th>
            <th style="width: 90px">操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="app in overview.recentApps" :key="app.id">
            <td>{{ app.name }}</td>
            <td><span class="tag" :class="tagOf(app.type)">{{ typeLabel(app.type) }}</span></td>
            <td class="muted">{{ formatTime(app.updatedAt) }}</td>
            <td><RouterLink :to="pathOf(app)">打开</RouterLink></td>
          </tr>
        </tbody>
      </table>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { studioApi } from '@/api/studio'
import { workspaceApi } from '@/api/workspace'
import type { Metrics, Quota, StudioApp, StudioOverview } from '@/api/types'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const overview = ref<StudioOverview | null>(null)
const metrics = ref<Metrics | null>(null)
const quota = ref<Quota | null>(null)
const loading = ref(false)
const error = ref('')

const platforms = [
  { to: '/apps', label: '对话应用', desc: '在控制台直接体验 CHAT 应用并收集反馈' },
  { to: '/knowledge-bases', label: '知识库平台', desc: '文档入库、分块索引、网页同步与纠错回流' },
  { to: '/workflows', label: '工作流平台', desc: '画布编排节点，支持定时与 Webhook 触发器' },
  { to: '/agents', label: 'Agent 平台', desc: '绑定提示词、知识库、技能、插件与工具' },
  { to: '/plugins', label: '插件市场', desc: 'HTTP 插件与 OpenAPI 导入，跨应用复用' },
  { to: '/mcp', label: 'MCP Hub', desc: '注册 MCP 服务器，发现并试调用工具' },
  { to: '/skills', label: 'Skills Hub', desc: '沉淀可复用技能，在线试运行' },
  { to: '/team', label: '团队与邀请', desc: '邀请同事加入工作空间，支持多空间切换' }
]

async function load() {
  loading.value = true
  error.value = ''
  try {
    const [summary, metric, quotaView] = await Promise.all([
      studioApi.overview(),
      workspaceApi.metrics().catch(() => null),
      workspaceApi.quota().catch(() => null)
    ])
    overview.value = summary
    metrics.value = metric
    quota.value = quotaView
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    loading.value = false
  }
}

function percent(used?: number, total?: number) {
  if (!used || !total) {
    return '0%'
  }
  return `${Math.min(100, Math.round((used / total) * 100))}%`
}

function quotaClass(used?: number, total?: number) {
  if (!used || !total) {
    return ''
  }
  return used / total >= 0.9 ? 'tag-failed' : 'tag-ready'
}

function barHeight(tokens: number) {
  const max = Math.max(...(metrics.value?.daily || []).map((point) => point.tokens), 1)
  return `${Math.max(4, Math.round((tokens / max) * 100))}%`
}

function typeLabel(type: string) {
  if (type === 'WORKFLOW') return '工作流'
  if (type === 'AGENT') return 'Agent'
  return '对话'
}

function tagOf(type: string) {
  if (type === 'WORKFLOW') return 'tag-flow'
  if (type === 'AGENT') return 'tag-agent'
  return ''
}

function pathOf(app: StudioApp) {
  if (app.type === 'WORKFLOW') return `/workflows/${app.id}`
  if (app.type === 'AGENT') return `/agents/${app.id}`
  if (app.type === 'CHAT') return `/apps/${app.id}`
  return '/chat'
}

function formatTime(value: string) {
  if (!value) return '-'
  return new Date(value).toLocaleString('zh-CN', { hour12: false })
}

onMounted(load)
</script>

<style scoped>
.metric-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
  gap: 14px;
  margin-bottom: 16px;
}

.metric-card {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

/* KPI 卡片顶部色条：四个指标各用一个系列色，便于一眼区分 */
.stat-1 {
  border-top: 3px solid var(--series-1);
}

.stat-2 {
  border-top: 3px solid var(--series-3);
}

.stat-3 {
  border-top: 3px solid var(--series-5);
}

.stat-4 {
  border-top: 3px solid var(--series-4);
}

.bar {
  height: 6px;
  border-radius: 999px;
  background: var(--surface-muted);
  overflow: hidden;
  margin-top: 6px;
}

.bar span {
  display: block;
  height: 100%;
  border-radius: 999px;
  background: var(--primary);
}

.trend {
  margin-bottom: 16px;
}

.chart {
  display: flex;
  align-items: flex-end;
  gap: 8px;
  height: 140px;
  margin-top: 14px;
  padding-top: 6px;
}

.bar-col {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: flex-end;
  height: 100%;
  gap: 6px;
}

.bar-fill {
  width: 100%;
  max-width: 42px;
  border-radius: 6px 6px 2px 2px;
  background: var(--primary);
  min-height: 4px;
}

.bar-label {
  font-size: 10.5px;
  color: var(--text-muted);
  white-space: nowrap;
}

</style>
