<template>
  <div class="panel-wrap">
    <div v-if="error" class="alert-error">{{ error }}</div>

    <header class="panel-head">
      <div>
        <h2>本体数据</h2>
        <p>浏览实例与关系，选中实例后沿关系展开它的邻域。</p>
      </div>
      <div class="head-actions">
        <select v-model="typeFilter" class="select filter">
          <option value="">全部对象类型</option>
          <option v-for="type in objectTypes" :key="type.id" :value="type.id">{{ type.displayName }}</option>
        </select>
        <input v-model="keyword" class="input search" placeholder="搜索标题或属性" />
        <button class="btn btn-sm" :disabled="!selectedInstance" @click="openEdgeDialog">建关系</button>
        <button class="btn btn-primary btn-sm" @click="openInstanceDialog">新建实例</button>
      </div>
    </header>

    <div class="data-body">
      <aside class="list-col">
        <div v-if="!filteredInstances.length" class="empty-mini">没有匹配的实例。</div>
        <button
          v-for="item in filteredInstances"
          :key="item.id"
          :class="['inst-item', { active: item.id === selectedInstanceId }]"
          @click="selectInstance(item.id)"
        >
          <span class="inst-title">{{ item.title }}</span>
          <span class="inst-sub">{{ item.typeDisplayName }} · {{ item.businessKey }}</span>
        </button>
      </aside>

      <section class="graph-col">
        <GraphCanvas :slice="slice" :selected-id="selectedInstanceId" @select="selectInstance" />

        <div v-if="selectedInstance" class="detail-card">
          <header class="detail-head">
            <div>
              <strong>{{ selectedInstance.title }}</strong>
              <span class="detail-sub">{{ selectedInstance.typeDisplayName }} · {{ selectedInstance.businessKey }}</span>
            </div>
            <div class="detail-actions">
              <button class="btn btn-sm" @click="editInstance = selectedInstance">编辑</button>
              <button class="btn btn-sm btn-danger" @click="removeInstance(selectedInstance)">删除</button>
            </div>
          </header>
          <div v-if="Object.keys(selectedInstance.properties).length" class="prop-table">
            <div v-for="(value, key) in selectedInstance.properties" :key="key" class="prop-item">
              <span class="prop-key">{{ key }}</span>
              <span class="prop-value">{{ value ?? '-' }}</span>
            </div>
          </div>
          <div v-else class="empty-mini">该实例没有属性值。</div>
        </div>
      </section>
    </div>

    <div v-if="instanceDialog" class="modal-mask" @click.self="instanceDialog = false">
      <div class="modal">
        <h3>新建实例</h3>
        <div class="field">
          <label>对象类型</label>
          <select v-model="instanceForm.typeId" class="select" @change="onTypeChange">
            <option value="">请选择</option>
            <option v-for="type in objectTypes" :key="type.id" :value="type.id">{{ type.displayName }}</option>
          </select>
        </div>
        <div class="field">
          <label>业务主键</label>
          <input v-model="instanceForm.businessKey" class="input" placeholder="类型内唯一，例如 ML-8" />
        </div>
        <div class="field">
          <label>标题</label>
          <input v-model="instanceForm.title" class="input" placeholder="展示名称" />
        </div>
        <div v-if="instanceProperties.length" class="field">
          <label>属性</label>
          <div v-for="prop in instanceProperties" :key="prop.apiName" class="prop-input">
            <span class="prop-label">
              {{ prop.displayName }}
              <i v-if="prop.required" class="req">*</i>
            </span>
            <input v-model="instanceForm.properties[prop.apiName]" class="input" :placeholder="prop.propertyType || 'TEXT'" />
          </div>
        </div>
        <div class="modal-actions">
          <button class="btn" @click="instanceDialog = false">取消</button>
          <button class="btn btn-primary" :disabled="saving" @click="createInstance">保存</button>
        </div>
      </div>
    </div>

    <div v-if="edgeDialog" class="modal-mask" @click.self="edgeDialog = false">
      <div class="modal">
        <h3>新建关系</h3>
        <div class="field">
          <label>关系类型</label>
          <select v-model="edgeForm.relationTypeId" class="select">
            <option value="">请选择</option>
            <option v-for="type in relationTypes" :key="type.id" :value="type.id">
              {{ type.displayName }}
            </option>
          </select>
        </div>
        <div class="field">
          <label>起点实例</label>
          <select v-model="edgeForm.fromId" class="select">
            <option v-for="item in instances" :key="item.id" :value="item.id">
              {{ item.title }}（{{ item.typeDisplayName }}）
            </option>
          </select>
        </div>
        <div class="field">
          <label>终点实例</label>
          <select v-model="edgeForm.toId" class="select">
            <option v-for="item in instances" :key="item.id" :value="item.id">
              {{ item.title }}（{{ item.typeDisplayName }}）
            </option>
          </select>
        </div>
        <div class="modal-actions">
          <button class="btn" @click="edgeDialog = false">取消</button>
          <button class="btn btn-primary" :disabled="saving" @click="createEdge">保存</button>
        </div>
      </div>
    </div>

    <div v-if="editInstance" class="modal-mask" @click.self="editInstance = null">
      <div class="modal">
        <h3>编辑实例</h3>
        <div class="field">
          <label>标题</label>
          <input v-model="editForm.title" class="input" />
        </div>
        <div v-for="(value, key) in editForm.properties" :key="key" class="field">
          <label>{{ key }}</label>
          <input v-model="editForm.properties[key]" class="input" />
        </div>
        <div class="modal-actions">
          <button class="btn" @click="editInstance = null">取消</button>
          <button class="btn btn-primary" :disabled="saving" @click="saveInstance">保存</button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import {
  ontologyApi,
  type GraphSlice,
  type OntologyEdge,
  type OntologyInstance,
  type OntologyType,
  type PropertyDef
} from '@/api/ontology'
import GraphCanvas from './GraphCanvas.vue'

const props = defineProps<{ spaceId: string }>()

const instances = ref<OntologyInstance[]>([])
const edges = ref<OntologyEdge[]>([])
const objectTypes = ref<OntologyType[]>([])
const relationTypes = ref<OntologyType[]>([])
const selectedInstanceId = ref('')
const slice = ref<GraphSlice>({ nodes: [], edges: [], seedIds: [], truncated: false })
const error = ref('')
const saving = ref(false)
const keyword = ref('')
const typeFilter = ref('')

const instanceDialog = ref(false)
const edgeDialog = ref(false)
const editInstance = ref<OntologyInstance | null>(null)

const instanceForm = ref({
  typeId: '',
  businessKey: '',
  title: '',
  properties: {} as Record<string, string>
})
const edgeForm = ref({ relationTypeId: '', fromId: '', toId: '' })
const editForm = ref({ title: '', properties: {} as Record<string, string> })

const selectedInstance = computed(
  () => instances.value.find((item) => item.id === selectedInstanceId.value) || null
)

const filteredInstances = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  return instances.value.filter((item) => {
    if (typeFilter.value && item.typeId !== typeFilter.value) {
      return false
    }
    if (!kw) {
      return true
    }
    if (item.title.toLowerCase().includes(kw) || item.businessKey.toLowerCase().includes(kw)) {
      return true
    }
    return Object.values(item.properties || {}).some((value) =>
      String(value ?? '').toLowerCase().includes(kw)
    )
  })
})

const instanceProperties = computed<PropertyDef[]>(() => {
  const type = objectTypes.value.find((item) => item.id === instanceForm.value.typeId)
  return type?.properties || []
})

onMounted(load)
watch(() => props.spaceId, load)

async function load() {
  if (!props.spaceId) {
    return
  }
  error.value = ''
  try {
    objectTypes.value = await ontologyApi.types(props.spaceId, 'OBJECT')
    relationTypes.value = await ontologyApi.types(props.spaceId, 'RELATION')
    instances.value = await ontologyApi.instances(props.spaceId)
    edges.value = await ontologyApi.edges(props.spaceId)
    if (selectedInstanceId.value) {
      await selectInstance(selectedInstanceId.value)
    }
  } catch (e) {
    error.value = e instanceof Error ? e.message : '加载失败'
  }
}

async function selectInstance(id: string) {
  selectedInstanceId.value = id
  try {
    slice.value = await ontologyApi.expand(props.spaceId, {
      seedIds: [id],
      maxHops: 2,
      nodeLimit: 40
    })
  } catch (e) {
    error.value = e instanceof Error ? e.message : '图查询失败'
  }
}

function openInstanceDialog() {
  instanceForm.value = { typeId: objectTypes.value[0]?.id || '', businessKey: '', title: '', properties: {} }
  instanceDialog.value = true
}

function onTypeChange() {
  instanceForm.value.properties = {}
}

async function createInstance() {
  if (!instanceForm.value.typeId || !instanceForm.value.businessKey.trim()) {
    error.value = '请选择类型并填写业务主键'
    return
  }
  saving.value = true
  error.value = ''
  try {
    const created = await ontologyApi.createInstance(props.spaceId, {
      typeId: instanceForm.value.typeId,
      businessKey: instanceForm.value.businessKey.trim(),
      title: instanceForm.value.title.trim() || instanceForm.value.businessKey.trim(),
      properties: instanceForm.value.properties
    })
    instanceDialog.value = false
    await load()
    await selectInstance(created.id)
  } catch (e) {
    error.value = e instanceof Error ? e.message : '创建失败'
  } finally {
    saving.value = false
  }
}

function openEdgeDialog() {
  edgeForm.value = {
    relationTypeId: relationTypes.value[0]?.id || '',
    fromId: selectedInstanceId.value,
    toId: ''
  }
  edgeDialog.value = true
}

async function createEdge() {
  if (!edgeForm.value.relationTypeId || !edgeForm.value.fromId || !edgeForm.value.toId) {
    error.value = '请选择关系类型与两端实例'
    return
  }
  saving.value = true
  error.value = ''
  try {
    await ontologyApi.createEdge(props.spaceId, edgeForm.value)
    edgeDialog.value = false
    await load()
    await selectInstance(selectedInstanceId.value)
  } catch (e) {
    error.value = e instanceof Error ? e.message : '创建关系失败'
  } finally {
    saving.value = false
  }
}

watch(editInstance, (value) => {
  if (!value) {
    return
  }
  const properties: Record<string, string> = {}
  Object.entries(value.properties || {}).forEach(([key, val]) => {
    properties[key] = val == null ? '' : String(val)
  })
  editForm.value = { title: value.title, properties }
})

async function saveInstance() {
  if (!editInstance.value) {
    return
  }
  saving.value = true
  error.value = ''
  try {
    await ontologyApi.updateInstance(editInstance.value.id, {
      title: editForm.value.title,
      properties: editForm.value.properties
    })
    editInstance.value = null
    await load()
    await selectInstance(selectedInstanceId.value)
  } catch (e) {
    error.value = e instanceof Error ? e.message : '保存失败'
  } finally {
    saving.value = false
  }
}

async function removeInstance(item: OntologyInstance) {
  if (!window.confirm(`删除实例「${item.title}」？相关连线会一并删除。`)) {
    return
  }
  try {
    await ontologyApi.removeInstance(item.id)
    selectedInstanceId.value = ''
    slice.value = { nodes: [], edges: [], seedIds: [], truncated: false }
    await load()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '删除失败'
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
  font-size: 12.5px;
  color: var(--text-muted);
}

.head-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.filter {
  width: auto;
  height: 30px;
  padding: 0 10px;
  font-size: 13px;
}

.search {
  width: 180px;
  height: 30px;
  font-size: 13px;
}

.data-body {
  display: grid;
  grid-template-columns: 260px minmax(0, 1fr);
  gap: 16px;
  align-items: start;
}

.list-col {
  display: flex;
  flex-direction: column;
  gap: 4px;
  max-height: 620px;
  overflow-y: auto;
  padding: 8px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
}

.inst-item {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 8px 10px;
  border: none;
  border-radius: var(--radius-sm);
  background: transparent;
  text-align: left;
  transition: background 0.15s;
}

.inst-item:hover {
  background: var(--surface-muted);
}

.inst-item.active {
  background: var(--primary-soft);
}

.inst-title {
  font-size: 13px;
  color: var(--text);
}

.inst-item.active .inst-title {
  color: var(--primary-text);
  font-weight: 500;
}

.inst-sub {
  font-size: 11px;
  color: var(--text-subtle);
}

.graph-col {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.detail-card {
  padding: 14px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
}

.detail-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
}

.detail-head strong {
  font-size: 14px;
}

.detail-sub {
  margin-left: 8px;
  font-size: 11.5px;
  color: var(--text-subtle);
}

.detail-actions {
  display: flex;
  gap: 6px;
}

.prop-table {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(180px, 1fr));
  gap: 6px 16px;
}

.prop-item {
  display: flex;
  justify-content: space-between;
  gap: 8px;
  padding: 6px 0;
  border-top: 1px solid var(--border);
  font-size: 12.5px;
}

.prop-key {
  color: var(--text-subtle);
}

.prop-value {
  color: var(--text);
  text-align: right;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.empty-mini {
  padding: 16px;
  text-align: center;
  font-size: 12.5px;
  color: var(--text-subtle);
}

.prop-input {
  display: grid;
  grid-template-columns: 120px minmax(0, 1fr);
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}

.prop-label {
  font-size: 12.5px;
  color: var(--text-muted);
}

.req {
  color: var(--danger);
  font-style: normal;
}

@media (max-width: 1100px) {
  .data-body {
    grid-template-columns: minmax(0, 1fr);
  }

  .list-col {
    max-height: 240px;
  }
}
</style>
