<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">知识库平台</h1>
        <p class="page-sub">文档解析、分块训练、混合检索与成员协作，都在这里。文件夹可以把知识库组织成目录树。</p>
      </div>
      <button class="btn btn-primary" @click="creating = !creating">新建知识库 / 文件夹</button>
    </div>

    <div v-if="error" class="alert alert-error">{{ error }}</div>

    <div v-if="creating" class="card card-pad create-panel">
      <div class="row row-wrap">
        <input v-model="draft.name" class="input" placeholder="名称，例如 售后知识库" style="max-width: 240px" />
        <input v-model="draft.description" class="input" placeholder="描述（可选）" style="max-width: 280px" />
        <select v-model="draft.type" class="select" style="max-width: 130px">
          <option value="DATASET">普通知识库</option>
          <option value="FOLDER">文件夹</option>
        </select>
        <select v-if="draft.type === 'DATASET'" v-model="draft.parentId" class="select" style="max-width: 160px">
          <option value="">根目录</option>
          <option v-for="folder in folders" :key="folder.id" :value="folder.id">{{ folder.name }}</option>
        </select>
        <button class="btn btn-primary" :disabled="busy || !draft.name.trim()" @click="create">创建</button>
        <button class="btn" @click="creating = false">取消</button>
      </div>
    </div>

    <div v-if="loading" class="empty"><span class="spinner" /> 加载中</div>
    <div v-else-if="!knowledgeBases.length" class="card empty">
      还没有知识库。点击「新建知识库」，上传文档后即可开始检索。
    </div>
    <div v-else class="kb-list">
      <div
        v-for="node in tree"
        :key="node.kb.id"
        class="card kb-card"
        :style="{ marginLeft: node.depth * 22 + 'px' }"
      >
        <div class="row">
          <span v-if="node.kb.type === 'FOLDER'" class="folder-icon">目录</span>
          <RouterLink :to="`/knowledge-bases/${node.kb.id}`" class="kb-name">{{ node.kb.name }}</RouterLink>
          <span class="space" />
          <span class="tag" :class="node.kb.type === 'FOLDER' ? 'tag-agent' : 'tag-flow'">
            {{ node.kb.type === 'FOLDER' ? '文件夹' : '知识库' }}
          </span>
        </div>
        <div class="kb-desc">{{ node.kb.description || '未填写描述' }}</div>
        <div class="row row-wrap mt-16">
          <span class="tag">{{ node.kb.documentCount }} 文档</span>
          <span class="tag">{{ node.kb.chunkCount }} 分块</span>
          <span class="tag">分块 {{ chunkModeLabel(node.kb.settings?.chunkMode) }}</span>
          <span class="tag">{{ node.kb.settings?.trainingMode === 'QA' ? 'QA 训练' : '常规训练' }}</span>
        </div>
        <div class="row row-wrap mt-16">
          <RouterLink :to="`/knowledge-bases/${node.kb.id}`" class="btn btn-sm btn-primary">打开</RouterLink>
          <select
            class="select move-select"
            :value="node.kb.parentId || ''"
            title="移动到目录"
            @change="move(node.kb, $event)"
          >
            <option value="">根目录</option>
            <option
              v-for="folder in folders"
              :key="folder.id"
              :value="folder.id"
              :disabled="folder.id === node.kb.id"
            >
              {{ folder.name }}
            </option>
          </select>
          <button class="btn btn-sm btn-danger" @click="remove(node.kb)">删除</button>
          <span class="space" />
          <span class="muted">{{ formatTime(node.kb.updatedAt) }}</span>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { kbApi } from '@/api/knowledge'
import type { KbView } from '@/api/types'

const knowledgeBases = ref<KbView[]>([])
const loading = ref(true)
const busy = ref(false)
const error = ref('')
const creating = ref(false)
const draft = reactive({ name: '', description: '', type: 'DATASET', parentId: '' })

interface TreeNode {
  kb: KbView
  depth: number
}

const folders = computed(() => knowledgeBases.value.filter((kb) => kb.type === 'FOLDER'))

/** 按 parentId 组装目录树；孤儿节点兜底显示在根层级，避免数据异常时整棵树消失。 */
const tree = computed<TreeNode[]>(() => {
  const nodes: TreeNode[] = []
  const walk = (parentId: string | null, depth: number) => {
    knowledgeBases.value
      .filter((kb) => (kb.parentId || null) === parentId)
      .forEach((kb) => {
        nodes.push({ kb, depth })
        walk(kb.id, depth + 1)
      })
  }
  walk(null, 0)
  const seen = new Set(nodes.map((node) => node.kb.id))
  knowledgeBases.value.filter((kb) => !seen.has(kb.id)).forEach((kb) => nodes.push({ kb, depth: 0 }))
  return nodes
})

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
    await kbApi.create({
      name: draft.name.trim(),
      description: draft.description.trim() || undefined,
      type: draft.type,
      parentId: draft.type === 'DATASET' && draft.parentId ? draft.parentId : undefined
    })
    creating.value = false
    draft.name = ''
    draft.description = ''
    draft.parentId = ''
    await load()
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    busy.value = false
  }
}

async function move(kb: KbView, event: Event) {
  const parentId = (event.target as HTMLSelectElement).value || null
  error.value = ''
  try {
    await kbApi.move(kb.id, parentId)
    await load()
  } catch (err) {
    error.value = (err as Error).message
    await load()
  }
}

async function remove(kb: KbView) {
  if (!window.confirm(`确定删除「${kb.name}」及其全部文档？`)) {
    return
  }
  try {
    await kbApi.remove(kb.id)
    await load()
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

.kb-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.kb-card {
  padding: 14px 18px;
  display: flex;
  flex-direction: column;
}

.folder-icon {
  font-size: 11px;
  padding: 1px 8px;
  border-radius: 999px;
  background: #fdf1e8;
  color: #9a5a16;
}

:root[data-theme='dark'] .folder-icon {
  background: #332416;
  color: #e9b27c;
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

.move-select {
  width: 140px;
  height: 30px;
  padding: 2px 8px;
  font-size: 12.5px;
}
</style>
