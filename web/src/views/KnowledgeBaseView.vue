<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">知识库平台</h1>
        <p class="page-sub">文档解析、分块训练、混合检索与成员协作，都在这里。</p>
      </div>
      <button class="btn btn-primary" @click="creating = !creating">新建知识库</button>
    </div>

    <div v-if="error" class="alert alert-error">{{ error }}</div>

    <div v-if="creating" class="card card-pad create-panel">
      <div class="row row-wrap">
        <input v-model="draft.name" class="input" placeholder="知识库名称，例如 售后知识库" style="max-width: 280px" />
        <input v-model="draft.description" class="input" placeholder="描述（可选）" style="max-width: 320px" />
        <select v-model="draft.type" class="select" style="max-width: 140px">
          <option value="DATASET">普通知识库</option>
          <option value="FOLDER">文件夹</option>
        </select>
        <button class="btn btn-primary" :disabled="busy || !draft.name.trim()" @click="create">创建</button>
        <button class="btn" @click="creating = false">取消</button>
      </div>
    </div>

    <div v-if="loading" class="empty"><span class="spinner" /> 加载中</div>
    <div v-else-if="!knowledgeBases.length" class="card empty">
      还没有知识库。点击「新建知识库」，上传文档后即可开始检索。
    </div>
    <div v-else class="grid-cards">
      <div v-for="kb in knowledgeBases" :key="kb.id" class="card kb-card">
        <div class="row">
          <RouterLink :to="`/knowledge-bases/${kb.id}`" class="kb-name">{{ kb.name }}</RouterLink>
          <span class="space" />
          <span class="tag" :class="kb.type === 'FOLDER' ? 'tag-agent' : 'tag-flow'">
            {{ kb.type === 'FOLDER' ? '文件夹' : '知识库' }}
          </span>
        </div>
        <div class="kb-desc">{{ kb.description || '未填写描述' }}</div>
        <div class="row row-wrap mt-16">
          <span class="tag">{{ kb.documentCount }} 文档</span>
          <span class="tag">{{ kb.chunkCount }} 分块</span>
          <span class="tag">分块 {{ chunkModeLabel(kb.settings?.chunkMode) }}</span>
          <span class="tag">{{ kb.settings?.trainingMode === 'QA' ? 'QA 训练' : '常规训练' }}</span>
        </div>
        <div class="row mt-16">
          <RouterLink :to="`/knowledge-bases/${kb.id}`" class="btn btn-sm btn-primary">打开</RouterLink>
          <button class="btn btn-sm btn-danger" @click="remove(kb)">删除</button>
          <span class="space" />
          <span class="muted">{{ formatTime(kb.updatedAt) }}</span>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { kbApi } from '@/api/knowledge'
import type { KbView } from '@/api/types'

const knowledgeBases = ref<KbView[]>([])
const loading = ref(true)
const busy = ref(false)
const error = ref('')
const creating = ref(false)
const draft = reactive({ name: '', description: '', type: 'DATASET' })

const chunkModeLabels: Record<string, string> = {
  SIZE: '固定长度',
  PARAGRAPH: '按段落',
  CHAR: '按字符',
  AI: 'AI 语义'
}

function chunkModeLabel(mode?: string) {
  return chunkModeLabels[mode || 'SIZE'] || mode || '固定长度'
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    knowledgeBases.value = await kbApi.list()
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
    const created = await kbApi.create({
      name: draft.name.trim(),
      description: draft.description.trim() || undefined,
      type: draft.type
    })
    knowledgeBases.value = [created, ...knowledgeBases.value]
    creating.value = false
    draft.name = ''
    draft.description = ''
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    busy.value = false
  }
}

async function remove(kb: KbView) {
  if (!window.confirm(`确定删除知识库「${kb.name}」及其全部文档？`)) {
    return
  }
  try {
    await kbApi.remove(kb.id)
    knowledgeBases.value = knowledgeBases.value.filter((item) => item.id !== kb.id)
  } catch (err) {
    error.value = (err as Error).message
  }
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

.kb-card {
  padding: 16px 18px;
  display: flex;
  flex-direction: column;
}

.kb-name {
  font-weight: 600;
  color: var(--text);
}

.kb-name:hover {
  color: var(--primary);
}

.kb-desc {
  margin-top: 6px;
  color: var(--text-muted);
  font-size: 12px;
  line-height: 1.6;
}
</style>
