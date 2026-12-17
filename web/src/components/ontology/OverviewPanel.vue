<template>
  <div class="panel-wrap">
    <div v-if="error" class="alert-error">{{ error }}</div>

    <div class="stat-grid">
      <div class="stat-card stat-1">
        <div class="stat-value">{{ overview?.objectTypes ?? 0 }}</div>
        <div class="stat-label">对象类型</div>
      </div>
      <div class="stat-card stat-2">
        <div class="stat-value">{{ overview?.relationTypes ?? 0 }}</div>
        <div class="stat-label">关系类型</div>
      </div>
      <div class="stat-card stat-3">
        <div class="stat-value">{{ overview?.instances ?? 0 }}</div>
        <div class="stat-label">对象实例</div>
      </div>
      <div class="stat-card stat-4">
        <div class="stat-value">{{ overview?.edges ?? 0 }}</div>
        <div class="stat-label">关系实例</div>
      </div>
    </div>

    <div class="two-col">
      <section class="card">
        <header class="card-head">
          <h3>模型骨架</h3>
          <button class="btn btn-sm" @click="emit('navigate', 'object')">补概念</button>
        </header>
        <div class="rows">
          <div class="row"><span>类型组</span><strong>{{ overview?.groups ?? 0 }}</strong></div>
          <div class="row"><span>动作类型</span><strong>{{ overview?.actionTypes ?? 0 }}</strong></div>
          <div class="row"><span>函数</span><strong>{{ overview?.functions ?? 0 }}</strong></div>
          <div class="row"><span>业务规则</span><strong>{{ overview?.ruleTypes ?? 0 }}</strong></div>
          <div class="row"><span>组织职责</span><strong>{{ overview?.responsibilities ?? 0 }}</strong></div>
          <div class="row"><span>流程阶段</span><strong>{{ overview?.processes ?? 0 }}</strong></div>
          <div class="row"><span>声明式映射</span><strong>{{ overview?.mappings ?? 0 }}</strong></div>
        </div>
      </section>

      <section class="card">
        <header class="card-head">
          <h3>质量哨兵</h3>
          <button class="btn btn-sm" @click="emit('navigate', 'health')">去体检</button>
        </header>
        <div class="rows">
          <div class="row">
            <span>未解决健康问题</span>
            <strong :class="{ warn: (overview?.openIssues ?? 0) > 0 }">{{ overview?.openIssues ?? 0 }}</strong>
          </div>
          <div class="row">
            <span>未解决本体缺口</span>
            <strong :class="{ warn: (overview?.openGaps ?? 0) > 0 }">{{ overview?.openGaps ?? 0 }}</strong>
          </div>
          <div class="row"><span>图谱引擎</span><strong class="mono">{{ engine }}</strong></div>
        </div>
      </section>
    </div>

    <section class="card">
      <header class="card-head">
        <h3>事实分布</h3>
        <span class="hint">按对象类型的实例数量</span>
      </header>
      <div v-if="!overview?.topTypes?.length" class="empty">还没有实例，先用声明式映射从知识库抽取，或手工录入。</div>
      <div v-else class="bars">
        <div v-for="(item, index) in overview.topTypes" :key="item.apiName" class="bar-row">
          <span class="bar-name">{{ item.displayName }}</span>
          <div class="bar-track">
            <div
              class="bar-fill"
              :style="{ width: barWidth(item.instanceCount), background: seriesColor(index) }"
            />
          </div>
          <span class="bar-value">{{ item.instanceCount }}</span>
        </div>
      </div>
    </section>

    <section class="card">
      <header class="card-head">
        <h3>连接分布</h3>
        <span class="hint">按关系类型的连线数量</span>
      </header>
      <div v-if="!overview?.topRelations?.length" class="empty">还没有关系连线。</div>
      <div v-else class="bars">
        <div v-for="(item, index) in overview.topRelations" :key="item.apiName" class="bar-row">
          <span class="bar-name">{{ item.displayName }}</span>
          <div class="bar-track">
            <div
              class="bar-fill"
              :style="{ width: barWidth(item.edgeCount), background: seriesColor(index) }"
            />
          </div>
          <span class="bar-value">{{ item.edgeCount }}</span>
        </div>
      </div>
    </section>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { ontologyApi, type OntologyOverview } from '@/api/ontology'

const props = defineProps<{ spaceId: string }>()
const emit = defineEmits<{ navigate: [string] }>()

const overview = ref<OntologyOverview | null>(null)
const engine = ref('-')
const error = ref('')

onMounted(load)
watch(() => props.spaceId, load)

async function load() {
  if (!props.spaceId) {
    return
  }
  error.value = ''
  try {
    overview.value = await ontologyApi.overview(props.spaceId)
    const info = await ontologyApi.engine(props.spaceId)
    engine.value = info.engine
  } catch (e) {
    error.value = e instanceof Error ? e.message : '概览加载失败'
  }
}

function maxOf(values: number[]) {
  return Math.max(1, ...values)
}

function barWidth(value: number) {
  const all = [
    ...(overview.value?.topTypes?.map((item) => item.instanceCount) ?? []),
    ...(overview.value?.topRelations?.map((item) => item.edgeCount) ?? [])
  ]
  const max = maxOf(all)
  return `${Math.max(4, Math.round((value / max) * 100))}%`
}

function seriesColor(index: number) {
  return `var(--series-${(index % 5) + 1})`
}
</script>

<style scoped>
.panel-wrap {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.stat-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
}

.stat-card {
  padding: 16px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
}

.stat-1 { border-top: 3px solid var(--series-1); }
.stat-2 { border-top: 3px solid var(--series-2); }
.stat-3 { border-top: 3px solid var(--series-3); }
.stat-4 { border-top: 3px solid var(--series-4); }

.stat-value {
  font-size: 26px;
  font-weight: 600;
  line-height: 1.2;
}

.stat-label {
  margin-top: 4px;
  font-size: 12px;
  color: var(--text-muted);
}

.two-col {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}

.card {
  padding: 16px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
}

.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.card-head h3 {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
}

.hint {
  font-size: 12px;
  color: var(--text-subtle);
}

.rows {
  display: flex;
  flex-direction: column;
}

.row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 0;
  border-top: 1px solid var(--border);
  font-size: 13px;
}

.row:first-child {
  border-top: none;
}

.row span {
  color: var(--text-muted);
}

.warn {
  color: var(--warning-text);
}

.mono {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 12px;
}

.bars {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.bar-row {
  display: grid;
  grid-template-columns: 120px minmax(0, 1fr) 52px;
  align-items: center;
  gap: 10px;
  font-size: 13px;
}

.bar-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--text-muted);
}

.bar-track {
  height: 8px;
  border-radius: 999px;
  background: var(--surface-sunken);
  overflow: hidden;
}

.bar-fill {
  height: 100%;
  border-radius: 999px;
  transition: width 0.3s;
}

.bar-value {
  text-align: right;
  font-variant-numeric: tabular-nums;
}

.empty {
  padding: 20px;
  text-align: center;
  font-size: 13px;
  color: var(--text-subtle);
  background: var(--surface-muted);
  border-radius: var(--radius-sm);
}

@media (max-width: 960px) {
  .stat-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .two-col { grid-template-columns: minmax(0, 1fr); }
}
</style>
