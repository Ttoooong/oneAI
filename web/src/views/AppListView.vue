<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">对话应用</h1>
        <p class="page-sub">创建可直接在控制台试用的 CHAT 应用，发布后还可通过分享链接或 API 使用。</p>
      </div>
      <div class="page-actions">
        <button class="btn btn-primary" @click="createOpen = !createOpen">+ 新建应用</button>
      </div>
    </div>

    <div v-if="error" class="alert alert-error">{{ error }}</div>

    <div v-if="createOpen" class="card card-pad create-panel">
      <div class="row-wrap">
        <div class="field">
          <label>应用名称</label>
          <input v-model="name" class="input" placeholder="例如：产品答疑助手" />
        </div>
        <div class="field">
          <label>开场白</label>
          <input v-model="openingMessage" class="input" placeholder="你好，有什么可以帮你？" />
        </div>
        <button class="btn btn-primary" :disabled="creating || !name.trim()" @click="createApp">
          {{ creating ? '创建中…' : '创建' }}
        </button>
      </div>
    </div>

    <div v-if="loading" class="empty">加载中…</div>
    <div v-else-if="!apps.length" class="empty">还没有对话应用，点击右上角新建。</div>

    <div v-else class="grid-cards">
      <div v-for="app in apps" :key="app.id" class="card card-pad app-card">
        <div class="app-head">
          <span class="app-icon">{{ (app.name || 'A').slice(0, 1) }}</span>
          <div class="app-meta">
            <div class="app-name">{{ app.name }}</div>
            <div class="muted app-desc">{{ app.description || '基于知识库的对话应用' }}</div>
          </div>
        </div>
        <div class="row app-tags">
          <span class="tag tag-ok">CHAT</span>
          <span v-if="app.published" class="tag tag-flow">已发布</span>
          <span v-else class="tag">草稿</span>
          <span class="muted">更新于 {{ formatTime(app.updatedAt) }}</span>
        </div>
        <div class="row app-actions">
          <RouterLink :to="`/apps/${app.id}`" class="btn btn-primary btn-sm">进入对话</RouterLink>
          <RouterLink :to="`/agents/${app.id}`" class="btn btn-sm">配置</RouterLink>
          <button class="btn btn-danger btn-sm" @click="remove(app)">删除</button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { ApiRequestError } from '@/api/client'
import { studioApi } from '@/api/studio'
import type { StudioApp } from '@/api/types'

const apps = ref<StudioApp[]>([])
const loading = ref(false)
const creating = ref(false)
const createOpen = ref(false)
const name = ref('')
const openingMessage = ref('')
const error = ref('')

onMounted(load)

async function load() {
  loading.value = true
  error.value = ''
  try {
    apps.value = await studioApi.apps('CHAT')
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '加载应用失败'
  } finally {
    loading.value = false
  }
}

async function createApp() {
  if (!name.value.trim()) {
    return
  }
  creating.value = true
  error.value = ''
  try {
    const config: Record<string, unknown> = {}
    if (openingMessage.value.trim()) {
      config.openingMessage = openingMessage.value.trim()
    }
    await studioApi.createApp({ name: name.value.trim(), type: 'CHAT', config })
    name.value = ''
    openingMessage.value = ''
    createOpen.value = false
    await load()
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '创建失败'
  } finally {
    creating.value = false
  }
}

async function remove(app: StudioApp) {
  if (!window.confirm(`确定删除「${app.name}」？该操作不可恢复。`)) {
    return
  }
  try {
    await studioApi.deleteApp(app.id)
    await load()
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '删除失败'
  }
}

function formatTime(value: string) {
  if (!value) {
    return ''
  }
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '' : date.toLocaleString('zh-CN', { hour12: false })
}
</script>

<style scoped>
.create-panel {
  margin-bottom: 18px;
}

.create-panel .row-wrap {
  align-items: flex-end;
}

.app-card {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.app-head {
  display: flex;
  align-items: center;
  gap: 10px;
}

.app-icon {
  width: 38px;
  height: 38px;
  border-radius: 10px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-weight: 700;
  color: #fff;
  background: linear-gradient(135deg, #3b82f6, #6366f1);
  flex-shrink: 0;
}

.app-meta {
  min-width: 0;
}

.app-name {
  font-size: 14.5px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.app-desc {
  font-size: 12px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.app-tags {
  font-size: 12px;
  align-items: center;
}

.app-actions {
  margin-top: auto;
  gap: 8px;
}
</style>
