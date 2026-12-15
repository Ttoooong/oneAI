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
        <select v-model="draft.parentId" class="select" style="max-width: 160px">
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

    <div v-else class="card tree">
      <div class="tree-head">
        <span>名称</span>
        <span>文档 / 分块</span>
        <span>移动到</span>
        <span>操作</span>
      </div>
      <div
        v-for="row in visibleRows"
        :key="row.kb.id"
        class="tree-row"
        :style="{ paddingLeft: `${8 + row.depth * 20}px` }"
      >
        <div class="tree-name">
          <button
            v-if="hasChildren(row.kb.id)"
            class="tree-toggle"
            type="button"
            @click="toggle(row.kb.id)"
          >{{ collapsed.includes(row.kb.id) ? '▸' : '▾' }}</button>
          <span v-else class="tree-toggle placeholder" />
          <span class="tree-icon">{{ row.kb.type === 'FOLDER' ? '📁' : '📄' }}</span>
          <RouterLink v-if="row.kb.type !== 'FOLDER'" :to="`/knowledge-bases/${row.kb.id}`" class="kb-name">
            {{ row.kb.name }}
          </RouterLink>
          <span v-else class="kb-name folder-name">{{ row.kb.name }}</span>
          <span class="tag" :class="row.kb.type === 'FOLDER' ? 'tag-agent' : 'tag-flow'">
            {{ row.kb.type === 'FOLDER' ? '文件夹' : '知识库' }}
          </span>
        </div>
        <div class="tree-meta muted">
          {{ row.kb.documentCount }} / {{ row.kb.chunkCount }}
        </div>
        <div>
          <select class="select move-select" :value="row.kb.parentId || ''" @change="move(row.kb, $event)">
            <option value="">根目录</option>
            <option
              v-for="folder in folders"
              :key="folder.id"
              :value="folder.id"
              :disabled="folder.id === row.kb.id"
            >{{ folder.name }}</option>
          </select>
        </div>
        <div class="row">
          <RouterLink v-if="row.kb.type !== 'FOLDER'" :to="`/knowledge-bases/${row.kb.id}`" class="btn btn-sm btn-primary">
            打开
          </RouterLink>
          <button class="btn btn-sm btn-danger" @click="remove(row.kb)">删除</button>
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
const collapsed = ref<string[]>([])
const draft = reactive({ name: '', description: '', type: 'DATASET', parentId: '' })

const folders = computed(() => knowledgeBases.value.filter((kb) => kb.type === 'FOLDER'))

interface TreeRow {
  kb: KbView
  depth: number
}

/** 把扁平的知识库列表按 parentId 组织成可折叠的目录树行。 */
const visibleRows = computed<TreeRow[]>(() => {
  const byParent = new Map<string, KbView[]>()
  for (const kb of knowledgeBases.value) {
    const key = kb.parentId || ''
    if (!byParent.has(key)) {
      byParent.set(key, [])
    }
    byParent.get(key)!.push(kb)
  }
  const rows: TreeRow[] = []
  const walk = (parentId: string, depth: number) => {
    for (const kb of byParent.get(parentId) || []) {
      rows.push({ kb, depth })
      if (depth < 8 && !collapsed.value.includes(kb.id)) {
        walk(kb.id, depth + 1)
      }
    }
  }
  walk('', 0)
  // 父节点不在当前租户可见范围时兜底展示，避免数据"消失"
  const shown = new Set(rows.map((row) => row.kb.id))
  for (const kb of knowledgeBases.value) {
    if (!shown.has(kb.id)) {
      rows.push({ kb, depth: 0 })
    }
  }
  return rows
})

function hasChildren(id: string) {
  return knowledgeBases.value.some((kb) => kb.parentId === id)
}

function toggle(id: string) {
  collapsed.value = collapsed.value.includes(id)
    ? collapsed.value.filter((item) => item !== id)
    : [...collapsed.value, id]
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
      type: draft.type,
      parentId: draft.parentId || undefined
    })
    knowledgeBases.value = [created, ...knowledgeBases.value]
    creating.value = false
    draft.name = ''
    draft.description = ''
    draft.parentId = ''
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    busy.value = false
  }
}

async function move(kb: KbView, event: Event) {
  const target = event.target as HTMLSelectElement
  try {
    const updated = await kbApi.move(kb.id, target.value || null)
    knowledgeBases.value = knowledgeBases.value.map((item) => (item.id === updated.id ? updated : item))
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
    knowledgeBases.value = knowledgeBases.value.filter((item) => item.id !== kb.id)
  } catch (err) {
    error.value = (err as Error).message
  }
}

onMounted(load)
</script>

<style scoped>
.create-panel {
  margin-bottom: 18px;
}

.tree {
  padding: 6px 0;
  overflow-x: auto;
}

.tree-head {
  display: grid;
  grid-template-columns: minmax(280px, 1fr) 120px 160px 180px;
  gap: 12px;
  padding: 10px 16px;
  font-size: 12px;
  color: var(--text-muted);
  border-bottom: 1px solid var(--border);
}

.tree-row {
  display: grid;
  grid-template-columns: minmax(280px, 1fr) 120px 160px 180px;
  align-items: center;
  gap: 12px;
  padding: 10px 16px;
  border-bottom: 1px solid #f1f4f8;
  font-size: 13px;
}

.tree-row:last-child {
  border-bottom: none;
}

.tree-row:hover {
  background: #fafbfd;
}

.tree-name {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.tree-toggle {
  width: 18px;
  height: 18px;
  border: none;
  background: transparent;
  color: var(--text-muted);
  font-size: 12px;
  padding: 0;
  flex-shrink: 0;
}

.tree-toggle.placeholder {
  display: inline-block;
}

.tree-icon {
  font-size: 14px;
}

.kb-name {
  font-weight: 500;
  color: var(--text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.kb-name:hover {
  color: var(--primary);
}

.folder-name {
  color: #475569;
}

.tree-meta {
  font-size: 12px;
}

.move-select {
  max-width: 150px;
  height: 30px;
  font-size: 12px;
}
</style>
