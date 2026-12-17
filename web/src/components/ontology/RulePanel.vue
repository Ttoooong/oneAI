<template>
  <div class="panel-wrap">
    <header class="panel-head">
      <div>
        <h2>规则试验台</h2>
        <p>挑一个事实运行规则：约束不满足会拦住写入，推理命中会给出业务结论。</p>
      </div>
      <div class="head-actions">
        <button class="btn btn-sm" :disabled="loading" @click="load">刷新</button>
      </div>
    </header>

    <div v-if="error" class="alert-error">{{ error }}</div>

    <div class="run-row">
      <select v-model="selectedInstance" class="select">
        <option value="">选择对象实例</option>
        <option v-for="instance in instances" :key="instance.id" :value="instance.id">
          {{ instance.title }}（{{ instance.typeDisplayName }}）
        </option>
      </select>
      <button class="btn btn-primary" :disabled="running || !selectedInstance" @click="evaluate">
        {{ running ? '评估中…' : '运行推理' }}
      </button>
    </div>

    <div v-if="result" class="result-card">
      <div class="result-head">
        <strong>{{ result.instanceTitle }}</strong>
        <span :class="['verdict', result.passed ? 'ok' : 'bad']">
          {{ result.passed ? '通过' : '存在违规' }}
        </span>
        <span class="tag">违规 {{ result.violations.length }} · 推理 {{ result.inferences.length }}</span>
      </div>

      <div v-if="result.violations.length" class="sect">
        <div class="sect-title">违规项</div>
        <div v-for="item in result.violations" :key="item.ruleId + item.message" class="violation">
          <span class="tag tag-warning">{{ item.severity }}</span>
          <div>
            <strong>{{ item.ruleName }}</strong>
            <p>{{ item.message }}</p>
            <p v-if="item.consequence" class="consequence">→ {{ item.consequence }}</p>
          </div>
        </div>
      </div>

      <div v-if="result.inferences.length" class="sect">
        <div class="sect-title">推理结论</div>
        <div v-for="item in result.inferences" :key="item.ruleId + item.conclusion" class="inference">
          <span class="tag">{{ item.ruleName }}</span>
          <div>
            <strong>{{ item.conclusion }}</strong>
            <p>{{ item.path }}</p>
          </div>
        </div>
      </div>

      <div class="sect">
        <div class="sect-title">推理过程</div>
        <ol class="path-list">
          <li v-for="(step, index) in result.path" :key="index">{{ step }}</li>
        </ol>
      </div>
    </div>

    <section class="rule-list">
      <div class="sect-title">当前空间的业务规则（{{ rules.length }}）</div>
      <div v-if="!rules.length" class="empty-line">还没有业务规则，可在「业务规则」里新增。</div>
      <div v-for="rule in rules" :key="rule.id" class="rule-row">
        <div class="rule-main">
          <strong>{{ rule.displayName }}</strong>
          <span class="tag">{{ rule.ruleSpec?.asConstraint ? '约束' : '推理' }}</span>
          <span class="tag">{{ rule.ruleSpec?.severity || 'ERROR' }}</span>
          <span v-if="rule.ruleSpec?.appliesToTypeApiName" class="tag">
            {{ rule.ruleSpec?.appliesToTypeApiName }}
          </span>
          <span v-if="rule.ruleSpec?.enabled === false" class="tag">已停用</span>
        </div>
        <code class="rule-code">{{ rule.ruleSpec?.condition || '未设置条件' }}</code>
        <div v-if="rule.ruleSpec?.consequence" class="rule-consequence">→ {{ rule.ruleSpec?.consequence }}</div>
      </div>
    </section>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import {
  ontologyApi,
  type OntologyInstance,
  type OntologyType,
  type RuleEvaluationResponse
} from '@/api/ontology'

const props = defineProps<{ spaceId: string }>()

const rules = ref<OntologyType[]>([])
const instances = ref<OntologyInstance[]>([])
const selectedInstance = ref('')
const result = ref<RuleEvaluationResponse | null>(null)
const loading = ref(false)
const running = ref(false)
const error = ref('')

onMounted(load)
watch(() => props.spaceId, load)

async function load() {
  if (!props.spaceId) {
    return
  }
  loading.value = true
  error.value = ''
  try {
    rules.value = await ontologyApi.types(props.spaceId, 'RULE')
    const page = await ontologyApi.instances(props.spaceId, { page: 0, size: 200 })
    instances.value = page.items
  } catch (e) {
    error.value = e instanceof Error ? e.message : '加载失败'
  } finally {
    loading.value = false
  }
}

async function evaluate() {
  if (!props.spaceId || !selectedInstance.value) {
    return
  }
  running.value = true
  error.value = ''
  try {
    result.value = await ontologyApi.evaluateRules(props.spaceId, selectedInstance.value)
  } catch (e) {
    error.value = e instanceof Error ? e.message : '推理失败'
    result.value = null
  } finally {
    running.value = false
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

.run-row {
  display: flex;
  gap: 8px;
}

.run-row .select {
  flex: 1;
  height: 34px;
}

.result-card {
  padding: 16px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.result-head {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.verdict {
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 11.5px;
  font-weight: 500;
}

.verdict.ok {
  background: var(--hue-flow-soft);
  color: var(--hue-flow);
}

.verdict.bad {
  background: var(--danger-soft, var(--surface-sunken));
  color: var(--danger);
}

.sect {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.sect-title {
  font-size: 12.5px;
  font-weight: 500;
  color: var(--text-muted);
}

.violation,
.inference {
  display: flex;
  gap: 10px;
  padding: 10px 12px;
  border-radius: var(--radius-sm);
  background: var(--surface-muted);
}

.violation p,
.inference p {
  margin: 2px 0 0;
  font-size: 12px;
  color: var(--text-muted);
}

.consequence {
  color: var(--text) !important;
}

.path-list {
  margin: 0;
  padding-left: 18px;
  font-size: 12.5px;
  line-height: 1.8;
  color: var(--text-muted);
}

.rule-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.rule-row {
  padding: 12px 14px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
}

.rule-main {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.rule-code {
  display: inline-block;
  margin-top: 8px;
  padding: 3px 8px;
  border-radius: 6px;
  background: var(--surface-muted);
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 11.5px;
  word-break: break-all;
}

.rule-consequence {
  margin-top: 6px;
  font-size: 12px;
  color: var(--text-muted);
}

.empty-line {
  padding: 20px;
  text-align: center;
  font-size: 12.5px;
  color: var(--text-subtle);
}
</style>
