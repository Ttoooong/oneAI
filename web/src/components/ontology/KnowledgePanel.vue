<template>
  <div class="panel-wrap">
    <div v-if="error" class="alert-error">{{ error }}</div>

    <header class="panel-head">
      <div>
        <h2>{{ mode === 'search' ? '知识库检索' : '知识库' }}</h2>
        <p v-if="mode === 'search'">
          用向量 + 关键词混合检索验证知识库召回效果，再决定哪些内容需要用映射灌进本体。
        </p>
        <p v-else>本体可以引用平台已有知识库作为抽取来源，这里展示可用知识库。</p>
      </div>
      <RouterLink to="/knowledge-bases" class="btn btn-sm">管理知识库</RouterLink>
    </header>

    <div v-if="!knowledgeBases.length" class="empty">还没有知识库。先到知识库页面创建并上传文档。</div>

    <template v-else>
      <div v-if="mode === 'search'" class="search-bar">
        <select v-model="selectedKb" class="select filter">
          <option v-for="kb in knowledgeBases" :key="kb.id" :value="kb.id">{{ kb.name }}</option>
        </select>
        <input v-model="query" class="input search" placeholder="输入问题，例如 联轴器适配哪些电机" @keyup.enter="doSearch" />
        <button class="btn btn-primary btn-sm" :disabled="searching" @click="doSearch">
          {{ searching ? '检索中…' : '检索' }}
        </button>
      </div>

      <div v-if="result" class="result-box">
        <div class="result-head">
          命中 {{ result.hits.length }} 条 · 模式 {{ result.mode }} · 耗时 {{ result.durationMs }}ms
        </div>
        <div v-for="hit in result.hits" :key="hit.chunkId" class="hit">
          <div class="hit-head">
            <span class="hit-doc">{{ hit.documentName }}</span>
            <span class="hit-score">{{ hit.score.toFixed(3) }}</span>
            <span v-if="hit.pageNo" class="hit-page">第 {{ hit.pageNo }} 页</span>
          </div>
          <p class="hit-content">{{ hit.content }}</p>
        </div>
        <div v-if="!result.hits.length" class="empty-mini">没有命中内容，试试换关键词。</div>
      </div>
    </template>

    <div v-if="mode === 'list'" class="kb-list">
      <div v-for="kb in knowledgeBases" :key="kb.id" class="kb-row">
        <div class="kb-main">
          <strong>{{ kb.name }}</strong>
          <span v-if="kb.description" class="kb-desc">{{ kb.description }}</span>
        </div>
        <span class="kb-meta">{{ kb.documentCount }} 文档 · {{ kb.chunkCount }} 分块</span>
        <RouterLink class="btn btn-sm" :to="`/knowledge-bases/${kb.id}`">查看</RouterLink>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { kbApi } from '@/api/knowledge'
import type { KbView, SearchResponse } from '@/api/types'

const props = defineProps<{ mode: 'list' | 'search' }>()

const knowledgeBases = ref<KbView[]>([])
const selectedKb = ref('')
const query = ref('')
const result = ref<SearchResponse | null>(null)
const error = ref('')
const searching = ref(false)

onMounted(load)

async function load() {
  error.value = ''
  try {
    knowledgeBases.value = await kbApi.list()
    if (knowledgeBases.value.length) {
      selectedKb.value = knowledgeBases.value[0].id
    }
  } catch (e) {
    error.value = e instanceof Error ? e.message : '加载失败'
  }
}

async function doSearch() {
  if (!selectedKb.value || !query.value.trim()) {
    error.value = '请选择知识库并输入查询词'
    return
  }
  searching.value = true
  error.value = ''
  try {
    result.value = await kbApi.search(selectedKb.value, { query: query.value.trim(), topK: 6 })
  } catch (e) {
    error.value = e instanceof Error ? e.message : '检索失败'
  } finally {
    searching.value = false
  }
}
</script>

<style scoped>
.panel-wrap {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.panel-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.panel-head h2 {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
}

.panel-head p {
  margin: 4px 0 0;
  max-width: 620px;
  font-size: 12.5px;
  color: var(--text-muted);
  line-height: 1.6;
}

.search-bar {
  display: flex;
  gap: 8px;
  align-items: center;
}

.filter {
  width: auto;
  height: 32px;
  padding: 0 10px;
  font-size: 13px;
}

.search {
  flex: 1;
  height: 32px;
  font-size: 13px;
}

.kb-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.kb-row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px 14px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
}

.kb-main {
  display: flex;
  align-items: baseline;
  gap: 8px;
  flex: 1;
  min-width: 0;
}

.kb-main strong {
  font-size: 14px;
}

.kb-desc {
  font-size: 12px;
  color: var(--text-muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.kb-meta {
  font-size: 12px;
  color: var(--text-subtle);
}

.result-box {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 14px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
}

.result-head {
  font-size: 12px;
  color: var(--text-subtle);
}

.hit {
  padding: 10px 0;
  border-top: 1px solid var(--border);
}

.hit-head {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
}

.hit-doc {
  font-weight: 500;
  color: var(--text);
}

.hit-score {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  color: var(--primary-text);
}

.hit-page {
  color: var(--text-subtle);
}

.hit-content {
  margin: 6px 0 0;
  font-size: 12.5px;
  color: var(--text-muted);
  line-height: 1.65;
  white-space: pre-wrap;
}

.empty {
  padding: 32px;
  text-align: center;
  font-size: 13px;
  color: var(--text-subtle);
  background: var(--surface);
  border: 1px dashed var(--border);
  border-radius: var(--radius);
}

.empty-mini {
  padding: 16px;
  text-align: center;
  font-size: 12.5px;
  color: var(--text-subtle);
}
</style>
