<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">应用</h1>
        <p class="page-sub">对话应用可以直接在控制台体验，也可以通过分享页与 OpenAI 兼容 API 对外提供服务。</p>
      </div>
      <div class="page-actions">
        <button class="btn" :disabled="loading" @click="load">刷新</button>
        <button class="btn btn-primary" @click="openCreate">新建对话应用</button>
      </div>
    </div>

    <div v-if="error" class="alert alert-error">{{ error }}</div>
    <div v-if="loading" class="card empty"><span class="spinner"></span> 加载中...</div>
    <div v-else-if="!apps.length" class="card empty">
      还没有对话应用。新建后会得到默认提示词与开场白，可直接开始对话。
    </div>

    <div v-else class="grid-cards">
      <article v-for="app in apps" :key="app.id" class="card card-pad app-card">
        <div class="row">
          <span class="app-icon">{{ (app.icon || 'C').slice(0, 2) }}</span>
          <div class="app-name">{{ app.name }}</div>
          <span v-if="app.published" class="tag tag-ready">已发布</span>
        </div>
        <p class="app-desc">{{ app.description || '未填写描述' }}</p>
        <div class="row app-foot">
          <span class="muted small">{{ opening(app) }}</span>
          <span class="space" />
          <RouterLink class="btn btn-sm btn-primary" :to="`/apps/${app.id}`">进入对话</RouterLink>
        </div>
      </article>
    </div>

    <div v-if="showCreate" class="modal-mask" @click.self="showCreate = false">
      <div class="modal">
        <h3>新建对话应用</h3>
        <div v-if="createError" class="alert alert-error">{{ createError }}</div>
        <div class="field">
          <label for="app-name">名称</label>
          <input id="app-name" v-model="form.name" class="input" maxlength="128" placeholder="例如：产品文档助手" />
        </div>
        <div class="field">
          <label for="app-desc">描述</label>
          <input id="app-desc" v-model="form.description" class="input" maxlength="512" placeholder="一句话说明用途" />
        </div>
        <div class="field">
          <label for="app-opening">开场白</label>
          <input id="app-opening" v-model="form.openingMessage" class="input" maxlength="512" />
        </div>
        <div class="row">
          <span class="space" />
          <button class="btn" @click="showCreate = false">取消</button>
          <button class="btn btn-primary" :disabled="creating" @click="create">
            <span v-if="creating" class="spinner"></span>
            创建
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ApiRequestError } from '@/api/client'
import { appApi } from '@/api/apps'
import type { StudioApp } from '@/api/types'

const router = useRouter()

const apps = ref<StudioApp[]>([])
const loading = ref(false)
const error = ref('')
const showCreate = ref(false)
const creating = ref(false)
const createError = ref('')
const form = reactive({ name: '', description: '', openingMessage: '' })

onMounted(load)

async function load() {
  loading.value = true
  error.value = ''
  try {
    apps.value = await appApi.list('CHAT')
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '加载应用失败'
  } finally {
    loading.value = false
  }
}

function openCreate() {
  form.name = ''
  form.description = ''
  form.openingMessage = '你好，我是你的智能助手，有什么可以帮你？'
  createError.value = ''
  showCreate.value = true
}

async function create() {
  if (!form.name.trim()) {
    createError.value = '请填写应用名称'
    return
  }
  creating.value = true
  createError.value = ''
  try {
    const config: Record<string, unknown> = {}
    if (form.openingMessage.trim()) {
      config.openingMessage = form.openingMessage.trim()
    }
    const app = await appApi.create({
      name: form.name.trim(),
      type: 'CHAT',
      description: form.description.trim() || undefined,
      config
    })
    showCreate.value = false
    router.push(`/apps/${app.id}`)
  } catch (ex) {
    createError.value = ex instanceof ApiRequestError ? ex.message : '创建失败'
  } finally {
    creating.value = false
  }
}

function opening(app: StudioApp) {
  const text = app.config?.openingMessage
  return typeof text === 'string' && text ? text.slice(0, 24) : '默认开场白'
}
</script>

<style scoped>
.app-card {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.app-icon {
  width: 30px;
  height: 30px;
  border-radius: 9px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 600;
  color: #fff;
  background: linear-gradient(135deg, #2563eb, #6366f1);
  flex-shrink: 0;
}

.app-name {
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.app-desc {
  margin: 0;
  min-height: 38px;
  color: var(--text-muted);
  font-size: 13px;
  line-height: 1.5;
}

.app-foot {
  margin-top: auto;
}

.small {
  font-size: 12px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
