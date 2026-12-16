<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">Agent 平台</h1>
        <p class="page-sub">为 Agent 绑定系统提示、知识库、技能与 MCP 工具，配置完即可在右侧直接对话。</p>
      </div>
      <button class="btn btn-primary" @click="creating = !creating">新建 Agent</button>
    </div>

    <div v-if="error" class="alert alert-error">{{ error }}</div>

    <div v-if="creating" class="card card-pad create-panel">
      <div class="row row-wrap">
        <input v-model="draftName" class="input" placeholder="Agent 名称，例如 售后助手" style="max-width: 300px" />
        <input v-model="draftDesc" class="input" placeholder="一句话描述（可选）" style="max-width: 360px" />
        <button class="btn btn-primary" :disabled="busy || !draftName.trim()" @click="create">创建并配置</button>
        <button class="btn" @click="creating = false">取消</button>
      </div>
    </div>

    <div v-if="loading" class="empty"><span class="spinner" /> 加载中</div>
    <div v-else-if="!apps.length" class="card empty">
      还没有 Agent。新建后会得到一个可直接对话的智能体，可继续绑定知识库、技能与工具。
    </div>
    <div v-else class="grid-cards">
      <div v-for="app in apps" :key="app.id" class="card link-card">
        <div class="row">
          <div class="title">{{ app.name }}</div>
          <span class="space" />
          <span v-if="app.published" class="tag tag-ready">已发布</span>
        </div>
        <div class="desc">{{ app.description || '未填写描述' }}</div>
        <div class="row row-wrap mt-16">
          <span class="tag tag-flow">{{ count(app, 'knowledgeBaseIds') }} 个知识库</span>
          <span class="tag tag-skill">{{ count(app, 'skillIds') }} 个技能</span>
          <span class="tag tag-mcp">{{ count(app, 'mcpServerIds') }} 个工具集</span>
        </div>
        <div class="row mt-16">
          <RouterLink :to="`/agents/${app.id}`" class="btn btn-sm btn-primary">打开配置</RouterLink>
          <button class="btn btn-sm" :disabled="busy" @click="togglePublish(app)">
            {{ app.published ? '取消发布' : '发布到门户' }}
          </button>
          <button class="btn btn-sm btn-danger" @click="remove(app)">删除</button>
          <span class="space" />
          <span class="muted">{{ formatTime(app.updatedAt) }}</span>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import { studioApi } from '@/api/studio'
import type { StudioApp } from '@/api/types'

const router = useRouter()
const apps = ref<StudioApp[]>([])
const loading = ref(true)
const busy = ref(false)
const error = ref('')
const creating = ref(false)
const draftName = ref('')
const draftDesc = ref('')

async function load() {
  loading.value = true
  try {
    apps.value = await studioApi.apps('AGENT')
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    loading.value = false
  }
}

async function create() {
  busy.value = true
  error.value = ''
  try {
    const app = await studioApi.createApp({
      name: draftName.value.trim(),
      type: 'AGENT',
      description: draftDesc.value.trim() || undefined
    })
    router.push(`/agents/${app.id}`)
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    busy.value = false
  }
}

async function togglePublish(app: StudioApp) {
  busy.value = true
  error.value = ''
  try {
    const updated = await studioApi.updateApp(app.id, { published: !app.published })
    const index = apps.value.findIndex((item) => item.id === app.id)
    if (index >= 0) {
      apps.value[index] = updated
    }
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    busy.value = false
  }
}

async function remove(app: StudioApp) {
  if (!window.confirm(`确定删除 Agent「${app.name}」？`)) {
    return
  }
  try {
    await studioApi.deleteApp(app.id)
    apps.value = apps.value.filter((item) => item.id !== app.id)
  } catch (err) {
    error.value = (err as Error).message
  }
}

function count(app: StudioApp, key: string) {
  const value = app.config?.[key]
  return Array.isArray(value) ? value.length : 0
}

function formatTime(value: string) {
  return value ? new Date(value).toLocaleString('zh-CN', { hour12: false }) : '-'
}

onMounted(load)
</script>

<style scoped>
.create-panel {
  margin-bottom: 18px;
}
</style>
