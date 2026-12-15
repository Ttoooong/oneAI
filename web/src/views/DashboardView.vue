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
      <div class="card stat">
        <div class="stat-value">{{ overview.knowledgeBases }}</div>
        <div class="stat-label">知识库 / {{ overview.documents }} 个文档</div>
      </div>
      <div class="card stat">
        <div class="stat-value">{{ overview.workflows }}</div>
        <div class="stat-label">工作流 / {{ overview.workflowRuns }} 次运行</div>
      </div>
      <div class="card stat">
        <div class="stat-value">{{ overview.agents }}</div>
        <div class="stat-label">Agent 应用</div>
      </div>
      <div class="card stat">
        <div class="stat-value">{{ overview.usage.totalTokens }}</div>
        <div class="stat-label">近 7 天 Token / {{ overview.usage.requestCount }} 次调用</div>
      </div>
    </div>

    <section v-if="quota" class="card card-pad quota-panel">
      <div class="row row-wrap">
        <h2 class="section-title no-margin">套餐与配额</h2>
        <span class="tag tag-flow">{{ quota.plan }}</span>
        <span class="space" />
        <template v-if="canManage">
          <select v-model="planDraft" class="select" style="max-width: 120px">
            <option value="FREE">FREE</option>
            <option value="PRO">PRO</option>
            <option value="TEAM">TEAM</option>
          </select>
          <button class="btn btn-sm" :disabled="savingQuota" @click="saveQuota">
            {{ savingQuota ? '保存中…' : '更新套餐' }}
          </button>
        </template>
      </div>
      <div class="quota-grid">
        <div>
          <div class="row quota-label">
            <span>本月 Token</span>
            <span class="muted">{{ quota.usedTokens }} / {{ quota.monthlyTokens }}</span>
          </div>
          <div class="bar"><i :style="{ width: percent(quota.tokenUsageRatio) }" /></div>
        </div>
        <div>
          <div class="row quota-label">
            <span>本月请求</span>
            <span class="muted">{{ quota.usedRequests }} / {{ quota.monthlyRequests }}</span>
          </div>
          <div class="bar"><i :style="{ width: percent(quota.requestUsageRatio) }" /></div>
        </div>
        <div class="quota-meta muted">
          <div>今日请求 {{ metrics?.requestsToday ?? 0 }} 次</div>
          <div>今日 Token {{ metrics?.tokensToday ?? 0 }}</div>
          <div>速率上限 {{ quota.rateLimitPerMinute }} 次/分钟</div>
        </div>
      </div>
      <div v-if="metrics?.topModels.length" class="muted top-models">
        今日模型：
        <span v-for="item in metrics.topModels" :key="item.model" class="tag">
          {{ item.model }} · {{ item.requests }} 次
        </span>
      </div>
    </section>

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
import { computed, onMounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { get, put } from '@/api/client'
import { studioApi } from '@/api/studio'
import type { MetricsOverview, QuotaView, StudioApp, StudioOverview } from '@/api/types'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const overview = ref<StudioOverview | null>(null)
const quota = ref<QuotaView | null>(null)
const metrics = ref<MetricsOverview | null>(null)
const planDraft = ref('FREE')
const savingQuota = ref(false)
const loading = ref(false)
const error = ref('')
const canManage = computed(() => auth.role === 'OWNER' || auth.role === 'ADMIN')

const platforms = [
  { to: '/knowledge-bases', label: '知识库平台', desc: '文档入库、分块索引、检索测试' },
  { to: '/workflows', label: '工作流平台', desc: '画布编排节点，运行并查看每步结果' },
  { to: '/agents', label: 'Agent 平台', desc: '绑定提示词、知识库、技能与工具' },
  { to: '/mcp', label: 'MCP Hub', desc: '注册 MCP 服务器，发现并试调用工具' },
  { to: '/skills', label: 'Skills Hub', desc: '沉淀可复用技能，在线试运行' }
]

async function load() {
  loading.value = true
  error.value = ''
  try {
    overview.value = await studioApi.overview()
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    loading.value = false
  }
  try {
    const [quotaView, metricsView] = await Promise.all([
      get<QuotaView>('/tenant/quota'),
      get<MetricsOverview>('/metrics/overview')
    ])
    quota.value = quotaView
    metrics.value = metricsView
    planDraft.value = quotaView.plan
  } catch {
    // 指标接口失败不影响工作台主数据展示
  }
}

async function saveQuota() {
  savingQuota.value = true
  error.value = ''
  try {
    quota.value = await put<QuotaView>('/tenant/quota', { plan: planDraft.value })
    if (metrics.value) {
      metrics.value.quota = quota.value
    }
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    savingQuota.value = false
  }
}

function percent(ratio: number) {
  return `${Math.round(Math.min(1, Math.max(0, ratio)) * 100)}%`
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
  return '/chat'
}

function formatTime(value: string) {
  if (!value) return '-'
  return new Date(value).toLocaleString('zh-CN', { hour12: false })
}

onMounted(load)
</script>

<style scoped>
.quota-panel {
  margin: 18px 0 8px;
}

.no-margin {
  margin: 0;
}

.quota-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr)) 220px;
  gap: 18px;
  margin-top: 14px;
  align-items: center;
}

.quota-label {
  font-size: 12.5px;
  margin-bottom: 6px;
}

.bar {
  height: 8px;
  border-radius: 999px;
  background: #eef2f8;
  overflow: hidden;
}

[data-theme='dark'] .bar {
  background: #1b273c;
}

.bar i {
  display: block;
  height: 100%;
  border-radius: 999px;
  background: linear-gradient(90deg, #2563eb, #7c3aed);
  transition: width 0.3s;
}

.quota-meta {
  font-size: 12.5px;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.top-models {
  margin-top: 12px;
  font-size: 12.5px;
}

@media (max-width: 860px) {
  .quota-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
