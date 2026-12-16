<template>
  <div class="panel-wrap">
    <div v-if="error" class="alert-error">{{ error }}</div>

    <header class="panel-head">
      <div>
        <h2>声明式映射</h2>
        <p>
          配置「知识库 → 本体」的抽取规则。执行时用模型从文本中抽实体与关系，
          只保留已定义类型，抽到的事实直接写入图谱。
        </p>
      </div>
      <div class="head-actions">
        <button class="btn btn-sm" @click="load">刷新</button>
        <button class="btn btn-primary btn-sm" @click="openCreate">新建映射</button>
      </div>
    </header>

    <div v-if="!mappings.length" class="empty">
      还没有映射。新建一个并指向知识库，就能把文档内容抽成图谱。
    </div>

    <div v-else class="map-list">
      <article v-for="item in mappings" :key="item.id" class="map-card">
        <header class="map-head">
          <strong>{{ item.name }}</strong>
          <span :class="['tag', statusClass(item.status)]">{{ statusText(item.status) }}</span>
          <span class="source">{{ sourceText(item.sourceKind) }}</span>
        </header>
        <p v-if="kbName(item.sourceRef)" class="map-kb">知识库：{{ kbName(item.sourceRef) }}</p>
        <p v-if="item.lastRunSummary" class="map-summary">{{ item.lastRunSummary }}</p>
        <p v-else class="map-summary muted">尚未执行</p>
        <footer class="map-foot">
          <button class="btn btn-sm btn-primary" :disabled="running === item.id" @click="run(item)">
            {{ running === item.id ? '抽取中…' : '执行抽取' }}
          </button>
          <button class="btn btn-sm" @click="openTextRun(item)">投喂文本</button>
          <button class="btn btn-sm btn-danger" @click="remove(item)">删除</button>
        </footer>
      </article>
    </div>

    <div v-if="dialog" class="modal-mask" @click.self="dialog = false">
      <div class="modal">
        <h3>新建映射</h3>
        <div class="field">
          <label>名称</label>
          <input v-model="form.name" class="input" placeholder="例如 产品手册抽取" />
        </div>
        <div class="field">
          <label>数据来源</label>
          <select v-model="form.sourceKind" class="select">
            <option value="KB_DOCUMENT">知识库文档</option>
            <option value="TEXT">手工文本</option>
          </select>
        </div>
        <div v-if="form.sourceKind === 'KB_DOCUMENT'" class="field">
          <label>关联知识库</label>
          <select v-model="form.sourceRef" class="select">
            <option value="">请选择</option>
            <option v-for="kb in knowledgeBases" :key="kb.id" :value="kb.id">{{ kb.name }}</option>
          </select>
        </div>
        <div class="field">
          <label>目标对象类型（可选）</label>
          <select v-model="form.targetTypeId" class="select">
            <option value="">由模型自行判定</option>
            <option v-for="type in objectTypes" :key="type.id" :value="type.id">{{ type.displayName }}</option>
          </select>
        </div>
        <div class="modal-actions">
          <button class="btn" @click="dialog = false">取消</button>
          <button class="btn btn-primary" :disabled="saving" @click="create">保存</button>
        </div>
      </div>
    </div>

    <div v-if="textRun" class="modal-mask" @click.self="textRun = null">
      <div class="modal">
        <h3>投喂文本抽取</h3>
        <div class="field">
          <label>文本内容</label>
          <textarea v-model="textContent" class="textarea" rows="8" placeholder="粘贴一段描述产品、部件、关系的内容" />
        </div>
        <div class="modal-actions">
          <button class="btn" @click="textRun = null">取消</button>
          <button class="btn btn-primary" :disabled="running === textRun.id" @click="runWithText">开始抽取</button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { ontologyApi, type OntologyMapping, type OntologyType } from '@/api/ontology'
import { kbApi } from '@/api/knowledge'
import type { KbView } from '@/api/types'

const props = defineProps<{ spaceId: string }>()

const mappings = ref<OntologyMapping[]>([])
const objectTypes = ref<OntologyType[]>([])
const knowledgeBases = ref<KbView[]>([])
const error = ref('')
const saving = ref(false)
const running = ref('')
const dialog = ref(false)
const textRun = ref<OntologyMapping | null>(null)
const textContent = ref('')
const form = ref({ name: '', sourceKind: 'KB_DOCUMENT', sourceRef: '', targetTypeId: '' })

onMounted(load)
watch(() => props.spaceId, load)

async function load() {
  if (!props.spaceId) {
    return
  }
  error.value = ''
  try {
    mappings.value = await ontologyApi.mappings(props.spaceId)
    objectTypes.value = await ontologyApi.types(props.spaceId, 'OBJECT')
    knowledgeBases.value = await kbApi.list()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '加载失败'
  }
}

function openCreate() {
  form.value = { name: '', sourceKind: 'KB_DOCUMENT', sourceRef: '', targetTypeId: '' }
  dialog.value = true
}

async function create() {
  if (!form.value.name.trim()) {
    error.value = '名称不能为空'
    return
  }
  saving.value = true
  error.value = ''
  try {
    await ontologyApi.createMapping(props.spaceId, {
      name: form.value.name.trim(),
      sourceKind: form.value.sourceKind,
      sourceRef: form.value.sourceRef || undefined,
      targetTypeId: form.value.targetTypeId || undefined
    })
    dialog.value = false
    await load()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '创建失败'
  } finally {
    saving.value = false
  }
}

async function run(item: OntologyMapping) {
  running.value = item.id
  error.value = ''
  try {
    const result = await ontologyApi.runMapping(item.id, { maxChunks: 20 })
    await load()
    if (result.createdObjects === 0 && result.createdRelations === 0) {
      error.value = `抽取完成，但没有新增内容：${result.summary}`
    }
  } catch (e) {
    error.value = e instanceof Error ? e.message : '抽取失败'
  } finally {
    running.value = ''
  }
}

function openTextRun(item: OntologyMapping) {
  textRun.value = item
  textContent.value = ''
}

async function runWithText() {
  if (!textRun.value || !textContent.value.trim()) {
    error.value = '请填写文本内容'
    return
  }
  const item = textRun.value
  running.value = item.id
  error.value = ''
  try {
    const result = await ontologyApi.runMapping(item.id, { text: textContent.value.trim() })
    textRun.value = null
    await load()
    if (result.createdObjects === 0 && result.createdRelations === 0) {
      error.value = `抽取完成，但没有新增内容：${result.summary}`
    }
  } catch (e) {
    error.value = e instanceof Error ? e.message : '抽取失败'
  } finally {
    running.value = ''
  }
}

async function remove(item: OntologyMapping) {
  if (!window.confirm(`删除映射「${item.name}」？已抽取的实例不会被删除。`)) {
    return
  }
  try {
    await ontologyApi.removeMapping(item.id)
    await load()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '删除失败'
  }
}

function kbName(ref?: string) {
  if (!ref) {
    return ''
  }
  return knowledgeBases.value.find((kb) => kb.id === ref)?.name || ''
}

function sourceText(kind: string) {
  return kind === 'TEXT' ? '手工文本' : '知识库文档'
}

function statusText(status: string) {
  switch (status) {
    case 'DONE':
      return '已完成'
    case 'RUNNING':
      return '执行中'
    case 'FAILED':
      return '失败'
    default:
      return '待执行'
  }
}

function statusClass(status: string) {
  if (status === 'DONE') {
    return 'tag-ready'
  }
  if (status === 'FAILED') {
    return 'tag-failed'
  }
  if (status === 'RUNNING') {
    return 'tag-processing'
  }
  return ''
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

.head-actions {
  display: flex;
  gap: 8px;
}

.map-list {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
  gap: 12px;
}

.map-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 14px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
}

.map-head {
  display: flex;
  align-items: center;
  gap: 8px;
}

.map-head strong {
  font-size: 14px;
}

.source {
  margin-left: auto;
  font-size: 11.5px;
  color: var(--text-subtle);
}

.map-kb {
  margin: 0;
  font-size: 12px;
  color: var(--text-muted);
}

.map-summary {
  margin: 0;
  font-size: 12px;
  color: var(--text-muted);
  line-height: 1.5;
}

.map-summary.muted {
  color: var(--text-subtle);
}

.map-foot {
  display: flex;
  gap: 6px;
  margin-top: auto;
  padding-top: 8px;
  border-top: 1px solid var(--border);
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
</style>
