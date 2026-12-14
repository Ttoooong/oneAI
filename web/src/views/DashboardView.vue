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
import type { StudioApp, StudioOverview } from '@/api/types'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const overview = ref<StudioOverview | null>(null)
const loading = ref(false)
const error = ref('')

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
