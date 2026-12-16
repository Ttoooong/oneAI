<template>
  <div class="panel-wrap">
    <div v-if="error" class="alert-error">{{ error }}</div>

    <header class="panel-head">
      <div>
        <h2>知识图谱全景</h2>
        <p>力导向图展示全部对象实例与关系连线；点击节点聚焦邻域，拖动节点可微调布局。</p>
      </div>
      <div class="head-actions">
        <select v-model="typeFilter" class="select filter">
          <option value="">全部对象类型</option>
          <option v-for="type in objectTypes" :key="type.id" :value="type.id">{{ type.displayName }}</option>
        </select>
        <input v-model="keyword" class="input search" placeholder="搜索标题或属性" />
        <button
          :class="['btn', 'btn-sm', { 'btn-primary': showEdgeLabels }]"
          title="显示或隐藏全部关系标签"
          @click="showEdgeLabels = !showEdgeLabels"
        >
          关系标签
        </button>
        <button class="btn btn-sm" :disabled="!selectedInstance" @click="openEdgeDialog">建关系</button>
        <button class="btn btn-primary btn-sm" @click="openInstanceDialog">新建实例</button>
      </div>
    </header>

    <div class="stat-strip">
      <div class="stat-item">
        <strong>{{ instances.length }}</strong>
        <span>对象实例</span>
      </div>
      <div class="stat-item">
        <strong>{{ edges.length }}</strong>
        <span>关系连线</span>
      </div>
      <div class="stat-item">
        <strong>{{ objectTypes.length }}</strong>
        <span>对象类型</span>
      </div>
      <div class="legend">
        <button
          v-for="item in typeLegend"
          :key="item.apiName"
          :class="['legend-chip', { active: legendFocus === item.apiName }]"
          :title="`点击只看「${item.displayName}」`"
          @click="toggleLegendFocus(item.apiName)"
        >
          <i class="legend-dot" :style="{ background: item.color }" />
          <span>{{ item.displayName }}</span>
          <em>{{ item.count }}</em>
        </button>
      </div>
    </div>

    <div class="data-body">
      <aside class="list-col">
        <div v-if="!filteredInstances.length" class="empty-mini">没有匹配的实例。</div>
        <button
          v-for="item in filteredInstances"
          :key="item.id"
          :class="['inst-item', { active: item.id === selectedInstanceId }]"
          @click="selectInstance(item.id)"
        >
          <i class="inst-dot" :style="{ background: colorOf(item.typeApiName) }" />
          <span class="inst-text">
            <span class="inst-title">{{ item.title }}</span>
            <span class="inst-sub">{{ item.typeDisplayName }} · {{ item.businessKey }}</span>
          </span>
        </button>
      </aside>

      <section class="graph-col">
        <GraphCanvas
          :slice="fullSlice"
          :selected-id="selectedInstanceId"
          :type-colors="typeColorMap"
          :show-edge-labels="showEdgeLabels"
          @select="selectInstance"
          @clear="clearSelection"
        />

        <div v-if="selectedInstance" class="detail-card">
          <header class="detail-head">
            <div class="detail-title">
              <i class="detail-dot" :style="{ background: colorOf(selectedInstance.typeApiName) }" />
              <div>
                <strong>{{ selectedInstance.title }}</strong>
                <span class="detail-sub">
                  {{ selectedInstance.typeDisplayName }} · {{ selectedInstance.businessKey }}
                </span>
              </div>
            </div>
            <div class="detail-actions">
              <button class="btn btn-sm" @click="editInstance = selectedInstance">编辑</button>
              <button class="btn btn-sm btn-danger" @click="removeInstance(selectedInstance)">删除</button>
            </div>
          </header>

          <div class="detail-grid">
            <div class="detail-section">
              <h4>属性</h4>
              <div v-if="Object.keys(selectedInstance.properties || {}).length" class="prop-table">
                <div v-for="(value, key) in selectedInstance.properties" :key="key" class="prop-item">
                  <span class="prop-key">{{ propertyLabel(selectedInstance.typeId, key) }}</span>
                  <span class="prop-value">{{ value ?? '-' }}</span>
                </div>
              </div>
              <div v-else class="empty-mini">该实例没有属性值。</div>
            </div>

            <div class="detail-section">
              <h4>关联关系 · {{ selectedNeighbors.length }}</h4>
              <div v-if="selectedNeighbors.length" class="neighbor-list">
                <button
                  v-for="rel in selectedNeighbors"
                  :key="rel.edgeId"
                  class="neighbor-item"
                  @click="selectInstance(rel.otherId)"
                >
                  <span class="rel-tag">{{ rel.out ? '→' : '←' }} {{ rel.relation }}</span>
                  <span class="rel-other">{{ rel.otherTitle }}</span>
                  <span class="rel-type">{{ rel.otherType }}</span>
                </button>
              </div>
              <div v-else class="empty-mini">该实例暂无关联关系。</div>
            </div>
          </div>
        </div>
        <div v-else class="graph-tip">
          点击图中任一节点，可高亮其一跳邻域并查看属性与关联关系；再次点击空白处取消聚焦。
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
          <label>{{ propertyLabel(editInstance.typeId, key) }}（{{ key }}）</label>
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
  type GraphEdge,
  type GraphNode,
  type GraphSlice,
  type OntologyEdge,
  type OntologyInstance,
  type OntologyType,
  type PropertyDef
} from '@/api/ontology'
import GraphCanvas from './GraphCanvas.vue'

const PALETTE = [
  '#3b82f6',
  '#f59e0b',
  '#10b981',
  '#8b5cf6',
  '#ec4899',
  '#06b6d4',
  '#f97316',
  '#84cc16',
  '#6366f1',
  '#e11d48',
  '#14b8a6',
  '#a855f7',
  '#eab308',
  '#0ea5e9',
  '#fb7185',
  '#22c55e'
]

const props = defineProps<{ spaceId: string }>()

const instances = ref<OntologyInstance[]>([])
const edges = ref<OntologyEdge[]>([])
const objectTypes = ref<OntologyType[]>([])
const relationTypes = ref<OntologyType[]>([])
const selectedInstanceId = ref('')
const error = ref('')
const saving = ref(false)
const keyword = ref('')
const typeFilter = ref('')
const showEdgeLabels = ref(false)
const legendFocus = ref('')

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

const instanceById = computed(() => {
  const map = new Map<string, OntologyInstance>()
  instances.value.forEach((item) => map.set(item.id, item))
  return map
})

const typeColorMap = computed<Record<string, string>>(() => {
  const map: Record<string, string> = {}
  objectTypes.value.forEach((type, index) => {
    map[type.apiName] = PALETTE[index % PALETTE.length]
  })
  return map
})

function colorOf(typeApiName: string) {
  if (typeColorMap.value[typeApiName]) {
    return typeColorMap.value[typeApiName]
  }
  const fallbackIndex = objectTypes.value.findIndex((type) => type.apiName === typeApiName)
  return PALETTE[(fallbackIndex >= 0 ? fallbackIndex : 0) % PALETTE.length]
}

const typeLegend = computed(() => {
  const counts = new Map<string, number>()
  instances.value.forEach((item) => counts.set(item.typeId, (counts.get(item.typeId) || 0) + 1))
  return objectTypes.value
    .map((type) => ({
      apiName: type.apiName,
      displayName: type.displayName,
      color: colorOf(type.apiName),
      count: counts.get(type.id) || 0
    }))
    .sort((a, b) => b.count - a.count)
})

function toggleLegendFocus(apiName: string) {
  legendFocus.value = legendFocus.value === apiName ? '' : apiName
}

const filteredInstances = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  return instances.value.filter((item) => {
    if (legendFocus.value && item.typeApiName !== legendFocus.value) {
      return false
    }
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

const fullSlice = computed<GraphSlice>(() => {
  const allowed = legendFocus.value
    ? new Set(
        instances.value
          .filter((item) => item.typeApiName === legendFocus.value)
          .map((item) => item.id)
      )
    : null
  const nodes: GraphNode[] = (allowed
    ? instances.value.filter((item) => allowed.has(item.id))
    : instances.value
  ).map((item) => ({
    id: item.id,
    typeId: item.typeId,
    typeApiName: item.typeApiName,
    typeDisplayName: item.typeDisplayName,
    title: item.title,
    businessKey: item.businessKey,
    hop: 0,
    properties: item.properties
  }))
  const nodeIds = new Set(nodes.map((node) => node.id))
  let graphEdges: GraphEdge[] = edges.value
    .filter((edge) => nodeIds.has(edge.fromId) && nodeIds.has(edge.toId))
    .map((edge) => ({
      id: edge.id,
      relationTypeId: edge.relationTypeId,
      relationDisplayName: edge.relationDisplayName,
      fromId: edge.fromId,
      toId: edge.toId,
      forward: true
    }))
  // 图谱聚焦到某个类型时，把该类型的所有关系都保留（两端都是同类型时由上面过滤）：这里额外放宽给同类型关系
  if (legendFocus.value && graphEdges.length === 0) {
    graphEdges = edges.value
      .filter((edge) => nodeIds.has(edge.fromId) || nodeIds.has(edge.toId))
      .map((edge) => ({
        id: edge.id,
        relationTypeId: edge.relationTypeId,
        relationDisplayName: edge.relationDisplayName,
        fromId: edge.fromId,
        toId: edge.toId,
        forward: true
      }))
  }
  return { nodes, edges: graphEdges, seedIds: [], truncated: false }
})

const selectedNeighbors = computed(() => {
  if (!selectedInstanceId.value) {
    return []
  }
  const result: {
    edgeId: string
    relation: string
    otherId: string
    otherTitle: string
    otherType: string
    out: boolean
  }[] = []
  edges.value.forEach((edge) => {
    if (edge.fromId === selectedInstanceId.value) {
      const other = instanceById.value.get(edge.toId)
      result.push({
        edgeId: edge.id,
        relation: edge.relationDisplayName,
        otherId: edge.toId,
        otherTitle: other?.title || edge.toTitle,
        otherType: other?.typeDisplayName || '',
        out: true
      })
    } else if (edge.toId === selectedInstanceId.value) {
      const other = instanceById.value.get(edge.fromId)
      result.push({
        edgeId: edge.id,
        relation: edge.relationDisplayName,
        otherId: edge.fromId,
        otherTitle: other?.title || edge.fromTitle,
        otherType: other?.typeDisplayName || '',
        out: false
      })
    }
  })
  return result
})

const instanceProperties = computed<PropertyDef[]>(() => {
  const type = objectTypes.value.find((item) => item.id === instanceForm.value.typeId)
  return type?.properties || []
})

function propertyLabel(typeId: string, apiName: string) {
  const type = objectTypes.value.find((item) => item.id === typeId)
  return type?.properties?.find((prop) => prop.apiName === apiName)?.displayName || apiName
}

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
    if (selectedInstanceId.value && !instances.value.some((item) => item.id === selectedInstanceId.value)) {
      selectedInstanceId.value = ''
    }
  } catch (e) {
    error.value = e instanceof Error ? e.message : '加载失败'
  }
}

function selectInstance(id: string) {
  selectedInstanceId.value = id
}

function clearSelection() {
  selectedInstanceId.value = ''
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
    selectInstance(created.id)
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
  gap: 14px;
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

.stat-strip {
  display: flex;
  align-items: center;
  gap: 18px;
  flex-wrap: wrap;
  padding: 10px 14px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
}

.stat-item {
  display: flex;
  align-items: baseline;
  gap: 6px;
  font-size: 12px;
  color: var(--text-muted);
}

.stat-item strong {
  font-size: 17px;
  color: var(--text);
}

.legend {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  flex: 1;
  justify-content: flex-end;
}

.legend-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 9px;
  border: 1px solid var(--border);
  border-radius: 999px;
  background: transparent;
  color: var(--text-muted);
  font-size: 12px;
  cursor: pointer;
  transition: all 0.15s;
}

.legend-chip:hover {
  border-color: var(--border-strong);
  color: var(--text);
}

.legend-chip.active {
  border-color: var(--primary);
  color: var(--primary-text, var(--primary));
  background: var(--primary-soft);
}

.legend-chip em {
  font-style: normal;
  font-size: 11px;
  opacity: 0.7;
}

.legend-dot {
  width: 9px;
  height: 9px;
  border-radius: 50%;
  flex-shrink: 0;
}

.data-body {
  display: grid;
  grid-template-columns: 235px minmax(0, 1fr);
  gap: 14px;
  align-items: start;
}

.list-col {
  display: flex;
  flex-direction: column;
  gap: 3px;
  max-height: 760px;
  overflow-y: auto;
  padding: 8px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
}

.inst-item {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 7px 9px;
  border: none;
  border-radius: var(--radius-sm);
  background: transparent;
  text-align: left;
  cursor: pointer;
  transition: background 0.15s;
}

.inst-item:hover {
  background: var(--surface-muted);
}

.inst-item.active {
  background: var(--primary-soft);
}

.inst-dot {
  width: 8px;
  height: 8px;
  margin-top: 4px;
  border-radius: 50%;
  flex-shrink: 0;
}

.inst-text {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.inst-title {
  font-size: 12.5px;
  color: var(--text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.inst-item.active .inst-title {
  color: var(--primary-text, var(--primary));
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
  min-width: 0;
}

.graph-tip {
  padding: 10px 14px;
  border: 1px dashed var(--border);
  border-radius: var(--radius);
  font-size: 12px;
  color: var(--text-subtle);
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
  margin-bottom: 12px;
}

.detail-title {
  display: flex;
  align-items: flex-start;
  gap: 8px;
}

.detail-dot {
  width: 10px;
  height: 10px;
  margin-top: 5px;
  border-radius: 50%;
  flex-shrink: 0;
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

.detail-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  gap: 18px;
}

.detail-section h4 {
  margin: 0 0 8px;
  font-size: 12px;
  font-weight: 600;
  color: var(--text-muted);
}

.prop-table {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(170px, 1fr));
  gap: 4px 14px;
}

.prop-item {
  display: flex;
  justify-content: space-between;
  gap: 8px;
  padding: 5px 0;
  border-top: 1px solid var(--border);
  font-size: 12.5px;
}

.prop-key {
  color: var(--text-subtle);
  white-space: nowrap;
}

.prop-value {
  color: var(--text);
  text-align: right;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.neighbor-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
  max-height: 220px;
  overflow-y: auto;
}

.neighbor-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 9px;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: var(--surface-muted);
  text-align: left;
  cursor: pointer;
  font-size: 12.5px;
  transition: border-color 0.15s;
}

.neighbor-item:hover {
  border-color: var(--primary);
}

.rel-tag {
  flex-shrink: 0;
  padding: 1px 6px;
  border-radius: 5px;
  background: var(--primary-soft);
  color: var(--primary-text, var(--primary));
  font-size: 11px;
  white-space: nowrap;
}

.rel-other {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--text);
  text-align: left;
}

.rel-type {
  flex-shrink: 0;
  font-size: 11px;
  color: var(--text-subtle);
}

.empty-mini {
  padding: 12px 4px;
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
    flex-direction: row;
    flex-wrap: wrap;
  }

  .detail-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
