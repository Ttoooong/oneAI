<template>
  <div class="ontology">
    <header class="o-head">
      <div class="o-title">
        <span class="o-icon">{{ space?.icon || '本' }}</span>
        <div>
          <h1>{{ space?.name || '本体工作台' }}</h1>
          <p>
            <span class="mono">{{ space?.spaceKey || '-' }}</span>
            <span class="sep">·</span>
            概念 {{ space?.objectTypeCount ?? 0 }} / 关系 {{ space?.relationTypeCount ?? 0 }}
            <span class="sep">·</span>
            事实 {{ space?.instanceCount ?? 0 }} / 连接 {{ space?.edgeCount ?? 0 }}
          </p>
        </div>
      </div>
      <div class="o-actions">
        <select v-model="currentSpaceId" class="select space-select" @change="onSpaceChange">
          <option v-for="item in spaces" :key="item.id" :value="item.id">{{ item.name }}</option>
        </select>
        <button class="btn btn-sm" @click="spaceDialog = true">新建空间</button>
        <button class="btn btn-sm" :disabled="loading" @click="reload">刷新</button>
      </div>
    </header>

    <div v-if="error" class="alert-error">{{ error }}</div>

    <div class="o-body">
      <div class="stage-bar">
        <button
          v-for="stage in STAGES"
          :key="stage.id"
          :class="['stage', { active: activeStageId === stage.id }]"
          @click="selectStage(stage.id)"
        >
          <span class="stage-name">{{ stage.label }}</span>
          <span class="stage-desc">{{ stage.desc }}</span>
        </button>
      </div>

      <nav class="sub-nav">
        <button
          v-for="id in activeStage.items"
          :key="id"
          :class="['chip', { active: section === id }]"
          @click="selectSection(id)"
        >
          {{ itemLabel(id) }}
          <em v-if="itemBadge(id) > 0">{{ itemBadge(id) }}</em>
        </button>
      </nav>

      <div class="o-panel">
        <OverviewPanel
          v-if="section === 'overview'"
          :space-id="currentSpaceId"
          @navigate="selectSection"
        />
        <TypePanel
          v-else-if="section === 'object'"
          :space-id="currentSpaceId"
          kind="OBJECT"
          @changed="reload"
        />
        <TypePanel
          v-else-if="section === 'relation'"
          :space-id="currentSpaceId"
          kind="RELATION"
          @changed="reload"
        />
        <TypePanel
          v-else-if="section === 'rule'"
          :space-id="currentSpaceId"
          kind="RULE"
          @changed="reload"
        />
        <div v-else-if="section === 'orgprocess'">
          <div class="section-tabs">
            <button
              v-for="tab in TAB_GROUPS.orgprocess"
              :key="tab.id"
              :class="['section-tab', { active: tabOf('orgprocess') === tab.id }]"
              @click="setTab('orgprocess', tab.id)"
            >
              {{ tab.label }}
            </button>
          </div>
          <TypePanel
            v-if="tabOf('orgprocess') === 'responsibility'"
            :space-id="currentSpaceId"
            kind="RESPONSIBILITY"
            @changed="reload"
          />
          <TypePanel v-else :space-id="currentSpaceId" kind="PROCESS" @changed="reload" />
        </div>
        <div v-else-if="section === 'extension'">
          <div class="section-tabs">
            <button
              v-for="tab in TAB_GROUPS.extension"
              :key="tab.id"
              :class="['section-tab', { active: tabOf('extension') === tab.id }]"
              @click="setTab('extension', tab.id)"
            >
              {{ tab.label }}
            </button>
          </div>
          <TypePanel
            v-if="tabOf('extension') === 'action'"
            :space-id="currentSpaceId"
            kind="ACTION"
            @changed="reload"
          />
          <TypePanel v-else :space-id="currentSpaceId" kind="FUNCTION" @changed="reload" />
        </div>
        <GroupPanel v-else-if="section === 'group'" :space-id="currentSpaceId" @changed="reload" />
        <MappingPanel v-else-if="section === 'mapping'" :space-id="currentSpaceId" />
        <GraphQueryPanel v-else-if="section === 'graphquery'" :space-id="currentSpaceId" />
        <InstancePanel v-else-if="section === 'instances'" :space-id="currentSpaceId" />
        <div v-else-if="section === 'knowledge'">
          <div class="section-tabs">
            <button
              v-for="tab in TAB_GROUPS.knowledge"
              :key="tab.id"
              :class="['section-tab', { active: tabOf('knowledge') === tab.id }]"
              @click="setTab('knowledge', tab.id)"
            >
              {{ tab.label }}
            </button>
          </div>
          <KnowledgePanel :mode="tabOf('knowledge') === 'search' ? 'search' : 'list'" />
        </div>
        <RulePanel v-else-if="section === 'reasoning'" :space-id="currentSpaceId" />
        <TracePanel v-else-if="section === 'trace'" :space-id="currentSpaceId" />
        <div v-else-if="section === 'quality'">
          <div class="section-tabs">
            <button
              v-for="tab in TAB_GROUPS.quality"
              :key="tab.id"
              :class="['section-tab', { active: tabOf('quality') === tab.id }]"
              @click="setTab('quality', tab.id)"
            >
              {{ tab.label }}
            </button>
          </div>
          <GovernancePanel
            :space-id="currentSpaceId"
            :mode="qualityMode"
            @changed="reload"
          />
        </div>
        <HistoryPanel v-else-if="section === 'history'" :space-id="currentSpaceId" />
        <div v-else-if="section === 'release'">
          <div class="section-tabs">
            <button
              v-for="tab in TAB_GROUPS.release"
              :key="tab.id"
              :class="['section-tab', { active: tabOf('release') === tab.id }]"
              @click="setTab('release', tab.id)"
            >
              {{ tab.label }}
            </button>
          </div>
          <PackagePanel
            :space-id="currentSpaceId"
            :mode="tabOf('release') === 'review' ? 'review' : 'package'"
          />
        </div>
        <TransferPanel v-else-if="section === 'transfer'" :space-id="currentSpaceId" @changed="reload" />
        <OpenPanel v-else-if="section === 'open'" :space-id="currentSpaceId" />
      </div>
    </div>

    <div v-if="spaceDialog" class="modal-mask" @click.self="spaceDialog = false">
      <div class="modal">
        <h3>新建本体空间</h3>
        <div class="field">
          <label>空间标识</label>
          <input v-model="newSpace.spaceKey" class="input" placeholder="例如 mech_drive" />
        </div>
        <div class="field">
          <label>名称</label>
          <input v-model="newSpace.name" class="input" placeholder="例如 机械传动域" />
        </div>
        <div class="field">
          <label>描述</label>
          <input v-model="newSpace.description" class="input" placeholder="选填" />
        </div>
        <div class="modal-actions">
          <button class="btn" @click="spaceDialog = false">取消</button>
          <button class="btn btn-primary" :disabled="saving" @click="createSpace">创建</button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ontologyApi, type OntologySpace } from '@/api/ontology'
import OverviewPanel from '@/components/ontology/OverviewPanel.vue'
import TypePanel from '@/components/ontology/TypePanel.vue'
import GroupPanel from '@/components/ontology/GroupPanel.vue'
import MappingPanel from '@/components/ontology/MappingPanel.vue'
import InstancePanel from '@/components/ontology/InstancePanel.vue'
import KnowledgePanel from '@/components/ontology/KnowledgePanel.vue'
import GovernancePanel from '@/components/ontology/GovernancePanel.vue'
import HistoryPanel from '@/components/ontology/HistoryPanel.vue'
import PackagePanel from '@/components/ontology/PackagePanel.vue'
import OpenPanel from '@/components/ontology/OpenPanel.vue'
import GraphQueryPanel from '@/components/ontology/GraphQueryPanel.vue'
import TracePanel from '@/components/ontology/TracePanel.vue'
import RulePanel from '@/components/ontology/RulePanel.vue'
import TransferPanel from '@/components/ontology/TransferPanel.vue'

const route = useRoute()
const router = useRouter()

const spaces = ref<OntologySpace[]>([])
const currentSpaceId = ref('')
const section = ref<string>('overview')
const loading = ref(false)
const saving = ref(false)
const error = ref('')
const spaceDialog = ref(false)
const newSpace = ref({ spaceKey: '', name: '', description: '' })

/** 合并后的二级标签：一个导航项内部切换，减少左侧菜单数量。 */
const TAB_GROUPS: Record<string, { id: string; label: string }[]> = {
  orgprocess: [
    { id: 'responsibility', label: '组织职责' },
    { id: 'process', label: '流程逻辑' }
  ],
  extension: [
    { id: 'action', label: '动作类型' },
    { id: 'function', label: '函数' }
  ],
  knowledge: [
    { id: 'list', label: '知识库列表' },
    { id: 'search', label: '检索测试' }
  ],
  quality: [
    { id: 'gap', label: '本体缺口' },
    { id: 'health', label: '健康问题' },
    { id: 'cleanup', label: '清理' }
  ],
  release: [
    { id: 'package', label: '模型版本' },
    { id: 'review', label: '引擎状态' }
  ]
}

/** 旧链接兼容：原独立导航项映射到合并后的页面与标签。 */
const SECTION_ALIAS: Record<string, { section: string; tab: string }> = {
  kbsearch: { section: 'knowledge', tab: 'search' },
  action: { section: 'extension', tab: 'action' },
  function: { section: 'extension', tab: 'function' },
  responsibility: { section: 'orgprocess', tab: 'responsibility' },
  process: { section: 'orgprocess', tab: 'process' },
  gap: { section: 'quality', tab: 'gap' },
  health: { section: 'quality', tab: 'health' },
  cleanup: { section: 'quality', tab: 'cleanup' },
  review: { section: 'release', tab: 'review' }
}

const tabState = ref<Record<string, string>>({})

function tabOf(key: string) {
  return tabState.value[key] || TAB_GROUPS[key][0].id
}

function setTab(key: string, id: string) {
  tabState.value = { ...tabState.value, [key]: id }
}

const qualityMode = computed<'GAP' | 'HEALTH' | 'CLEANUP'>(() => {
  const tab = tabOf('quality')
  if (tab === 'health') {
    return 'HEALTH'
  }
  if (tab === 'cleanup') {
    return 'CLEANUP'
  }
  return 'GAP'
})

const space = computed(() => spaces.value.find((item) => item.id === currentSpaceId.value) || null)

/** 四个阶段：把原来的一长列菜单收成两层，界面更像工作台而不是文件夹树。 */
const STAGES = [
  {
    id: 'model',
    label: '建模',
    desc: '概念 · 关系 · 规则',
    items: ['overview', 'object', 'relation', 'rule', 'orgprocess', 'extension', 'group']
  },
  {
    id: 'data',
    label: '数据',
    desc: '接入 · 事实 · 问图',
    items: ['mapping', 'knowledge', 'graphquery', 'instances']
  },
  {
    id: 'reason',
    label: '推理',
    desc: '规则 · 依据 · 质量',
    items: ['reasoning', 'trace', 'quality']
  },
  {
    id: 'release',
    label: '发布',
    desc: '版本 · 集成',
    items: ['release', 'transfer', 'open', 'history']
  }
]

const ITEM_LABELS: Record<string, string> = {
  overview: '概览',
  object: '对象类型',
  relation: '关系类型',
  rule: '业务规则',
  orgprocess: '组织与流程',
  extension: '动作与函数',
  group: '类型组',
  mapping: '文本灌入',
  knowledge: '知识库',
  graphquery: '问图台',
  instances: '事实地图',
  reasoning: '规则试验台',
  trace: '事实链回溯',
  quality: '质量检查',
  release: '模型版本',
  transfer: '模型搬运',
  open: '集成入口',
  history: '变更轨迹'
}

const lastByStage = ref<Record<string, string>>({})

const activeStageId = computed(() => stageOf(section.value))
const activeStage = computed(
  () => STAGES.find((stage) => stage.id === activeStageId.value) || STAGES[0]
)

function stageOf(id: string) {
  const hit = STAGES.find((stage) => stage.items.includes(id))
  return hit ? hit.id : 'model'
}

function itemLabel(id: string) {
  return ITEM_LABELS[id] || id
}

function itemBadge(id: string) {
  if (id === 'object') {
    return space.value?.objectTypeCount ?? 0
  }
  if (id === 'relation') {
    return space.value?.relationTypeCount ?? 0
  }
  if (id === 'instances') {
    return space.value?.instanceCount ?? 0
  }
  return 0
}

onMounted(async () => {
  const initial = typeof route.query.section === 'string' ? route.query.section : 'overview'
  const alias = SECTION_ALIAS[initial]
  if (alias) {
    tabState.value = { ...tabState.value, [alias.section]: alias.tab }
    section.value = alias.section
    lastByStage.value = { ...lastByStage.value, [stageOf(alias.section)]: alias.section }
  } else {
    section.value = initial
    lastByStage.value = { ...lastByStage.value, [stageOf(initial)]: initial }
  }
  await loadSpaces()
})

watch(section, (value) => {
  router.replace({ query: { ...route.query, section: value } })
})

async function loadSpaces() {
  loading.value = true
  error.value = ''
  try {
    spaces.value = await ontologyApi.spaces()
    const fromQuery = typeof route.query.space === 'string' ? route.query.space : ''
    if (fromQuery && spaces.value.some((item) => item.id === fromQuery)) {
      currentSpaceId.value = fromQuery
    } else if (!currentSpaceId.value || !spaces.value.some((item) => item.id === currentSpaceId.value)) {
      currentSpaceId.value = spaces.value[0]?.id || ''
    }
  } catch (e) {
    error.value = e instanceof Error ? e.message : '本体空间加载失败'
  } finally {
    loading.value = false
  }
}

async function reload() {
  await loadSpaces()
}

function selectSection(id: string) {
  section.value = id
  const stageId = stageOf(id)
  lastByStage.value = { ...lastByStage.value, [stageId]: id }
}

/** 切换阶段时回到该阶段上次停留的页面。 */
function selectStage(id: string) {
  const stage = STAGES.find((item) => item.id === id)
  if (!stage) {
    return
  }
  selectSection(lastByStage.value[id] || stage.items[0])
}

function onSpaceChange() {
  router.replace({ query: { ...route.query, space: currentSpaceId.value } })
}

async function createSpace() {
  if (!newSpace.value.spaceKey.trim() || !newSpace.value.name.trim()) {
    error.value = '空间标识与名称不能为空'
    return
  }
  saving.value = true
  error.value = ''
  try {
    const created = await ontologyApi.createSpace({
      spaceKey: newSpace.value.spaceKey.trim(),
      name: newSpace.value.name.trim(),
      description: newSpace.value.description.trim()
    })
    spaceDialog.value = false
    newSpace.value = { spaceKey: '', name: '', description: '' }
    await loadSpaces()
    currentSpaceId.value = created.id
  } catch (e) {
    error.value = e instanceof Error ? e.message : '创建失败'
  } finally {
    saving.value = false
  }
}
</script>

<style scoped>
.ontology {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.o-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.o-title {
  display: flex;
  align-items: center;
  gap: 12px;
}

.o-icon {
  width: 40px;
  height: 40px;
  border-radius: 10px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 16px;
  font-weight: 600;
  color: var(--primary-on);
  background: var(--primary);
  box-shadow: var(--shadow-brand);
}

.o-title h1 {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
}

.o-title p {
  margin: 2px 0 0;
  font-size: 12px;
  color: var(--text-muted);
}

.o-title .sep {
  margin: 0 6px;
  color: var(--text-subtle);
}

.mono {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  color: var(--text-subtle);
}

.o-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.space-select {
  width: auto;
  min-width: 160px;
  height: 30px;
  padding: 0 10px;
  font-size: 13px;
}

.o-body {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

/* 阶段条：四块并排，替代原来的长列表侧栏 */
.stage-bar {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 8px;
  padding: 8px;
  border: 1px solid var(--border);
  border-radius: calc(var(--radius) + 2px);
  background: linear-gradient(180deg, var(--surface), var(--surface-muted));
}

.stage {
  display: flex;
  flex-direction: column;
  gap: 2px;
  align-items: flex-start;
  padding: 10px 14px;
  border: 1px solid transparent;
  border-radius: var(--radius);
  background: transparent;
  text-align: left;
  cursor: pointer;
  transition: background 0.15s, border-color 0.15s, color 0.15s;
}

.stage:hover {
  background: var(--surface);
}

.stage.active {
  background: var(--surface);
  border-color: var(--primary);
  box-shadow: var(--shadow-sm, 0 1px 2px rgba(0, 0, 0, 0.06));
}

.stage-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-muted);
}

.stage.active .stage-name {
  color: var(--primary-text);
}

.stage-desc {
  font-size: 11.5px;
  color: var(--text-subtle);
}

/* 阶段内的页面胶囊 */
.sub-nav {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 12px;
  border: 1px solid var(--border);
  border-radius: 999px;
  background: var(--surface);
  color: var(--text-muted);
  font-size: 12.5px;
  cursor: pointer;
  transition: border-color 0.15s, color 0.15s, background 0.15s;
}

.chip:hover {
  border-color: var(--border-strong);
  color: var(--text);
}

.chip.active {
  background: var(--primary-soft);
  border-color: var(--primary);
  color: var(--primary-text);
  font-weight: 500;
}

.chip em {
  font-style: normal;
  font-size: 10.5px;
  padding: 0 5px;
  border-radius: 999px;
  background: var(--surface-sunken);
  color: var(--text-subtle);
}

.o-panel {
  min-width: 0;
}

.section-tabs {
  display: flex;
  gap: 4px;
  margin-bottom: 12px;
  padding: 3px;
  border-radius: var(--radius-sm);
  background: var(--surface-muted);
  width: fit-content;
}

.section-tab {
  padding: 5px 12px;
  border: none;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-muted);
  font-size: 12.5px;
  cursor: pointer;
}

.section-tab:hover {
  color: var(--text);
}

.section-tab.active {
  background: var(--surface);
  color: var(--primary-text);
  font-weight: 500;
  box-shadow: var(--shadow-sm, 0 1px 2px rgba(0, 0, 0, 0.06));
}

@media (max-width: 760px) {
  .stage-bar {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
