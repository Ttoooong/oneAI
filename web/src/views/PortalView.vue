<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">应用门户</h1>
        <p class="page-sub">已发布的工作流、Agent 与对话应用都会出现在这里，直接点进去就能对话。</p>
      </div>
      <div class="page-actions">
        <button class="btn" :disabled="loading" @click="load">
          <span v-if="loading" class="spinner" />
          <span v-else>刷新</span>
        </button>
      </div>
    </div>

    <div v-if="error" class="alert alert-error">{{ error }}</div>

    <div v-if="loading" class="card empty"><span class="spinner" /> 加载中...</div>

    <template v-else>
      <div v-if="!items.length" class="card empty">
        <p class="empty-title">还没有已发布的应用</p>
        <p class="muted">
          在工作流平台或 Agent 平台创建应用后，点击卡片上的「发布」，它就会出现在这个门户里。
        </p>
        <div class="row empty-actions">
          <RouterLink class="btn" to="/workflows">去创建工作流</RouterLink>
          <RouterLink class="btn" to="/agents">去创建 Agent</RouterLink>
        </div>
      </div>

      <div v-else class="portal-grid">
        <article v-for="item in items" :key="item.id" class="card portal-card">
          <div class="row">
            <span class="portal-icon" :class="typeOf(item.type)">{{ iconOf(item) }}</span>
            <div class="portal-name">{{ item.name }}</div>
          </div>
          <p class="portal-desc">{{ item.description || '未填写描述' }}</p>
          <p class="portal-opening">{{ item.openingMessage }}</p>
          <div class="row portal-foot">
            <span class="tag" :class="typeClass(item.type)">{{ typeLabel(item.type) }}</span>
            <span class="space" />
            <RouterLink class="btn btn-sm btn-primary" :to="`/apps/${item.id}`">开始对话</RouterLink>
          </div>
        </article>
      </div>

      <p v-if="draftCount > 0" class="muted draft-tip">
        还有 {{ draftCount }} 个未发布的应用，发布后才会出现在门户中。
      </p>
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { ApiRequestError } from '@/api/client'
import { studioApi } from '@/api/studio'
import type { PortalItem } from '@/api/types'

const items = ref<PortalItem[]>([])
const draftCount = ref(0)
const loading = ref(false)
const error = ref('')

onMounted(load)

async function load() {
  loading.value = true
  error.value = ''
  try {
    const portal = await studioApi.portal()
    items.value = portal.published
    draftCount.value = portal.draftCount
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '加载门户失败'
  } finally {
    loading.value = false
  }
}

function typeLabel(type: string) {
  if (type === 'WORKFLOW') {
    return '工作流'
  }
  if (type === 'AGENT') {
    return 'Agent'
  }
  return '对话'
}

function typeClass(type: string) {
  if (type === 'WORKFLOW') {
    return 'tag-flow'
  }
  if (type === 'AGENT') {
    return 'tag-agent'
  }
  return ''
}

function typeOf(type: string) {
  if (type === 'WORKFLOW') {
    return 'flow'
  }
  if (type === 'AGENT') {
    return 'agent'
  }
  return 'chat'
}

function iconOf(item: PortalItem) {
  if (item.icon && item.icon.length <= 2) {
    return item.icon
  }
  return item.name.slice(0, 1)
}
</script>

<style scoped>
.portal-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
  gap: 16px;
}

.portal-card {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 18px;
}

.portal-icon {
  width: 34px;
  height: 34px;
  border-radius: 10px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 13px;
  font-weight: 600;
  color: #fff;
  background: linear-gradient(135deg, #2563eb, #6366f1);
  flex-shrink: 0;
}

.portal-icon.flow {
  background: linear-gradient(135deg, #0f8a8a, #14b8a6);
}

.portal-icon.agent {
  background: linear-gradient(135deg, #7a4dd1, #a855f7);
}

.portal-name {
  font-weight: 600;
  font-size: 15px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.portal-desc {
  margin: 0;
  min-height: 36px;
  color: var(--text-muted);
  font-size: 13px;
  line-height: 1.5;
}

.portal-opening {
  margin: 0;
  padding: 9px 11px;
  border-radius: 8px;
  background: #f5f7fb;
  color: var(--text-muted);
  font-size: 12.5px;
  line-height: 1.5;
}

:root[data-theme='dark'] .portal-opening {
  background: #16223a;
}

.portal-foot {
  margin-top: auto;
}

.empty-title {
  margin: 0 0 6px;
  font-size: 15px;
  font-weight: 600;
  color: var(--text);
}

.empty-actions {
  justify-content: center;
  margin-top: 14px;
}

.draft-tip {
  margin-top: 16px;
  font-size: 12.5px;
}
</style>
