<template>
  <div class="ontology">
    <header class="o-head">
      <div class="o-title">
        <span class="o-icon">{{ space?.icon || '本' }}</span>
        <div>
          <h1>{{ space?.name || '本体空间' }}</h1>
          <p>
            <span class="mono">{{ space?.spaceKey || '-' }}</span>
            <span class="sep">·</span>
            对象类型 {{ space?.objectTypeCount ?? 0 }} / 关系类型 {{ space?.relationTypeCount ?? 0 }}
            <span class="sep">·</span>
            实例 {{ space?.instanceCount ?? 0 }} / 关系 {{ space?.edgeCount ?? 0 }}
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
      <aside class="o-nav">
        <div v-for="group in navGroups" :key="group.title" class="o-nav-group">
          <div class="o-nav-title">{{ group.title }}</div>
          <button
            v-for="item in group.items"
            :key="item.id"
            :class="['o-nav-item', { active: section === item.id }]"
            @click="selectSection(item.id)"
          >
            <span class="o-nav-label">{{ item.label }}</span>
            <span v-if="item.badge !== undefined && item.badge > 0" class="o-badge">{{ item.badge }}</span>
          </button>
        </div>
      </aside>

      <section class="o-panel">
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
          v-else-if="section === 'action'"
          :space-id="currentSpaceId"
          kind="ACTION"
          @changed="reload"
        />
        <TypePanel
          v-else-if="section === 'function'"
          :space-id="currentSpaceId"
          kind="FUNCTION"
          @changed="reload"
        />
        <TypePanel
          v-else-if="section === 'rule'"
          :space-id="currentSpaceId"
          kind="RULE"
          @changed="reload"
        />
        <TypePanel
          v-else-if="section === 'responsibility'"
          :space-id="currentSpaceId"
          kind="RESPONSIBILITY"
          @changed="reload"
        />
        <TypePanel
          v-else-if="section === 'process'"
          :space-id="currentSpaceId"
          kind="PROCESS"
          @changed="reload"
        />
        <GroupPanel v-else-if="section === 'group'" :space-id="currentSpaceId" @changed="reload" />
        <MappingPanel v-else-if="section === 'mapping'" :space-id="currentSpaceId" />
        <GraphQueryPanel v-else-if="section === 'graphquery'" :space-id="currentSpaceId" />
        <InstancePanel v-else-if="section === 'instances'" :space-id="currentSpaceId" />
        <KnowledgePanel v-else-if="section === 'knowledge'" mode="list" />
        <KnowledgePanel v-else-if="section === 'kbsearch'" mode="search" />
        <RulePanel v-else-if="section === 'reasoning'" :space-id="currentSpaceId" />
        <TracePanel v-else-if="section === 'trace'" :space-id="currentSpaceId" />
        <GovernancePanel
          v-else-if="section === 'gap'"
          :space-id="currentSpaceId"
          mode="GAP"
          @changed="reload"
        />
        <GovernancePanel
          v-else-if="section === 'health'"
          :space-id="currentSpaceId"
          mode="HEALTH"
          @changed="reload"
        />
        <GovernancePanel
          v-else-if="section === 'cleanup'"
          :space-id="currentSpaceId"
          mode="CLEANUP"
          @changed="reload"
        />
        <HistoryPanel v-else-if="section === 'history'" :space-id="currentSpaceId" />
        <PackagePanel v-else-if="section === 'package'" :space-id="currentSpaceId" mode="package" />
        <PackagePanel v-else-if="section === 'review'" :space-id="currentSpaceId" mode="review" />
        <TransferPanel v-else-if="section === 'transfer'" :space-id="currentSpaceId" @changed="reload" />
        <OpenPanel v-else-if="section === 'open'" :space-id="currentSpaceId" />
      </section>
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

const space = computed(() => spaces.value.find((item) => item.id === currentSpaceId.value) || null)

const navGroups = computed(() => [
  {
    title: '本体建模',
    items: [
      { id: 'overview', label: '概览' },
      { id: 'object', label: '对象类型', badge: space.value?.objectTypeCount },
      { id: 'relation', label: '关系类型', badge: space.value?.relationTypeCount },
      { id: 'action', label: '动作类型' },
      { id: 'rule', label: '业务规则' },
      { id: 'responsibility', label: '组织职责' },
      { id: 'process', label: '流程逻辑' },
      { id: 'group', label: '类型组' },
      { id: 'function', label: '函数' }
    ]
  },
  {
    title: '数据接入',
    items: [
      { id: 'mapping', label: '声明式映射' },
      { id: 'knowledge', label: '知识库' },
      { id: 'kbsearch', label: '知识库检索' },
      { id: 'graphquery', label: '图谱查询' }
    ]
  },
  {
    title: '质量治理',
    items: [
      { id: 'reasoning', label: '规则推理' },
      { id: 'trace', label: '推理追溯' },
      { id: 'gap', label: '本体缺口' },
      { id: 'health', label: '健康问题' },
      { id: 'cleanup', label: '清理' },
      { id: 'history', label: '历史' }
    ]
  },
  {
    title: '发布',
    items: [
      { id: 'package', label: '定义包' },
      { id: 'review', label: '评审与运行' },
      { id: 'transfer', label: '导入导出' },
      { id: 'open', label: '开放' }
    ]
  },
  {
    title: '本体数据',
    items: [{ id: 'instances', label: '实例与图谱', badge: space.value?.instanceCount }]
  }
])

onMounted(async () => {
  const initial = typeof route.query.section === 'string' ? route.query.section : 'overview'
  section.value = initial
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
  display: grid;
  grid-template-columns: 196px minmax(0, 1fr);
  gap: 16px;
  align-items: start;
}

.o-nav {
  position: sticky;
  top: 16px;
  display: flex;
  flex-direction: column;
  gap: 14px;
  padding: 12px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
}

.o-nav-title {
  padding: 0 8px 6px;
  font-size: 10px;
  letter-spacing: 0.12em;
  text-transform: uppercase;
  color: var(--text-subtle);
}

.o-nav-group {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.o-nav-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 7px 8px;
  border: none;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-muted);
  font-size: 13px;
  text-align: left;
  transition: background 0.15s, color 0.15s;
}

.o-nav-item:hover {
  background: var(--surface-muted);
  color: var(--text);
}

.o-nav-item.active {
  background: var(--primary-soft);
  color: var(--primary-text);
  font-weight: 500;
}

.o-badge {
  min-width: 18px;
  height: 18px;
  padding: 0 5px;
  border-radius: 999px;
  background: var(--surface-sunken);
  color: var(--text-subtle);
  font-size: 10px;
  line-height: 18px;
  text-align: center;
}

.o-nav-item.active .o-badge {
  background: var(--primary-soft-strong);
  color: var(--primary-text);
}

.o-panel {
  min-width: 0;
}

@media (max-width: 960px) {
  .o-body {
    grid-template-columns: minmax(0, 1fr);
  }

  .o-nav {
    position: static;
    flex-direction: row;
    flex-wrap: wrap;
  }
}
</style>
