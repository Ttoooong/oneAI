<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">工作流平台</h1>
        <p class="page-sub">用画布把开始、检索、模型、工具、条件、HTTP 等节点串成可运行流程。</p>
      </div>
      <button class="btn btn-primary" @click="creating = !creating">新建工作流</button>
    </div>

    <div v-if="error" class="alert alert-error">{{ error }}</div>

    <div v-if="creating" class="card card-pad create-panel">
      <div class="row row-wrap">
        <input v-model="draftName" class="input" placeholder="工作流名称，例如 售后分流" style="max-width: 320px" />
        <input v-model="draftDesc" class="input" placeholder="一句话描述（可选）" style="max-width: 380px" />
        <button class="btn btn-primary" :disabled="busy || !draftName.trim()" @click="create">创建并打开</button>
        <button class="btn" @click="creating = false">取消</button>
      </div>
    </div>

    <div v-if="loading" class="empty"><span class="spinner" /> 加载中</div>
    <div v-else-if="!apps.length" class="card empty">
      还没有工作流。点击「新建工作流」，系统会生成一个「开始 → AI 回答 → 输出」的可运行流程图。
    </div>
    <div v-else class="grid-cards">
      <div v-for="app in apps" :key="app.id" class="card link-card">
        <div class="row">
          <div class="title space">{{ app.name }}</div>
          <span v-if="app.published" class="tag tag-ready">已发布</span>
          <span class="tag tag-flow">{{ nodeCount(app) }} 个节点</span>
        </div>
        <div class="desc">{{ app.description || '未填写描述' }}</div>
        <div class="row mt-16">
          <RouterLink :to="`/workflows/${app.id}`" class="btn btn-sm btn-primary">打开画布</RouterLink>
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
    apps.value = await studioApi.apps('WORKFLOW')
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
      type: 'WORKFLOW',
      description: draftDesc.value.trim() || undefined
    })
    router.push(`/workflows/${app.id}`)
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
  if (!window.confirm(`确定删除工作流「${app.name}」？`)) {
    return
  }
  try {
    await studioApi.deleteApp(app.id)
    apps.value = apps.value.filter((item) => item.id !== app.id)
  } catch (err) {
    error.value = (err as Error).message
  }
}

function nodeCount(app: StudioApp) {
  const nodes = app.config?.graph?.nodes
  return Array.isArray(nodes) ? nodes.length : 0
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
