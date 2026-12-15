<template>
  <div>
    <h1 class="page-title">模型路由</h1>
    <p class="page-sub">供应商 → 模型定义 → 路由别名。网关按别名解析，失败自动降级并熔断</p>

    <div v-if="error" class="alert alert-error">{{ error }}</div>
    <div v-if="notice" class="alert alert-success">{{ notice }}</div>

    <section class="card card-pad">
      <div class="head">
        <h2 class="section-title">供应商</h2>
        <span class="hint">凭据加密存储，创建后不再回显</span>
      </div>
      <div class="form-grid">
        <input v-model="providerForm.name" class="input" placeholder="供应商名称，例如：OpenAI 生产" />
        <select v-model="providerForm.protocol" class="select">
          <option value="openai">openai 兼容</option>
          <option value="minimax">minimax</option>
          <option value="spring-ai">spring-ai</option>
          <option value="fake">fake（本地模拟）</option>
        </select>
        <input v-model="providerForm.baseUrl" class="input" placeholder="Base URL，例如 https://api.openai.com/v1" />
        <input v-model="providerForm.apiKey" class="input" type="password" placeholder="API Key（可留空）" />
        <button class="btn btn-primary" :disabled="savingProvider" @click="createProvider">
          {{ savingProvider ? '提交中...' : '添加供应商' }}
        </button>
      </div>

      <table v-if="catalog.providers.length">
        <thead>
          <tr>
            <th>名称</th>
            <th>协议</th>
            <th>端点</th>
            <th>凭据</th>
            <th>状态</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="provider in catalog.providers" :key="provider.id">
            <td>{{ provider.name }}</td>
            <td><span class="tag">{{ provider.protocol }}</span></td>
            <td class="muted">{{ provider.baseUrl || '—' }}</td>
            <td>{{ provider.hasCredential ? '已配置' : '未配置' }}</td>
            <td>
              <span class="tag" :class="provider.enabled ? 'tag-ready' : 'tag-failed'">
                {{ provider.enabled ? '启用' : '停用' }}
              </span>
            </td>
            <td class="right">
              <button class="btn btn-sm btn-danger" @click="removeProvider(provider)">删除</button>
            </td>
          </tr>
        </tbody>
      </table>
      <div v-else class="empty">还没有供应商，先添加一个模型接入</div>
    </section>

    <section class="card card-pad">
      <h2 class="section-title">模型定义</h2>
      <div class="form-grid">
        <select v-model="definitionForm.providerId" class="select">
          <option value="">选择供应商</option>
          <option v-for="provider in catalog.providers" :key="provider.id" :value="provider.id">
            {{ provider.name }}
          </option>
        </select>
        <input v-model="definitionForm.modelKey" class="input" placeholder="上游模型名，例如 gpt-4o-mini" />
        <input v-model="definitionForm.displayName" class="input" placeholder="展示名（可留空）" />
        <select v-model="definitionForm.capability" class="select">
          <option value="CHAT">对话</option>
          <option value="EMBEDDING">向量化</option>
        </select>
        <input v-model.number="definitionForm.inputPricePerMillion" class="input" type="number" min="0" step="0.01" placeholder="输入价格 / 百万 token" />
        <input v-model.number="definitionForm.outputPricePerMillion" class="input" type="number" min="0" step="0.01" placeholder="输出价格 / 百万 token" />
        <button class="btn btn-primary" :disabled="savingDefinition" @click="createDefinition">
          {{ savingDefinition ? '提交中...' : '添加模型' }}
        </button>
      </div>

      <table v-if="catalog.definitions.length">
        <thead>
          <tr>
            <th>模型</th>
            <th>供应商</th>
            <th>能力</th>
            <th>上下文</th>
            <th>价格（输入 / 输出）</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="definition in catalog.definitions" :key="definition.id">
            <td>
              <div>{{ definition.displayName || definition.modelKey }}</div>
              <small class="muted">{{ definition.modelKey }}</small>
            </td>
            <td class="muted">{{ definition.providerName }}</td>
            <td><span class="tag">{{ definition.capability === 'CHAT' ? '对话' : '向量化' }}</span></td>
            <td class="muted">{{ definition.contextWindow }}</td>
            <td class="muted">{{ priceLabel(definition) }}</td>
            <td class="right">
              <button class="btn btn-sm btn-danger" @click="removeDefinition(definition)">删除</button>
            </td>
          </tr>
        </tbody>
      </table>
      <div v-else class="empty">还没有模型定义</div>
    </section>

    <section class="card card-pad">
      <h2 class="section-title">路由别名</h2>
      <div class="form-grid">
        <input v-model="routeForm.alias" class="input" placeholder="对外模型名，例如 gpt-4o-mini" />
        <select v-model="routeForm.strategy" class="select">
          <option value="PRIORITY">优先级降级</option>
          <option value="WEIGHTED">权重优先</option>
        </select>
        <button class="btn btn-primary" :disabled="savingRoute" @click="createRoute">
          {{ savingRoute ? '提交中...' : '创建路由' }}
        </button>
      </div>

      <div class="targets">
        <div class="targets-head">
          <strong>路由目标</strong>
          <span class="muted">勾选后按顺序降级；权重高的先承接流量</span>
        </div>
        <div v-for="target in routeTargets" :key="target.modelId" class="target-row">
          <label class="check">
            <input v-model="target.selected" type="checkbox" />
            <span>{{ target.label }}</span>
          </label>
          <label class="mini-field">
            优先级
            <input v-model.number="target.priority" class="input" type="number" min="1" />
          </label>
          <label class="mini-field">
            权重
            <input v-model.number="target.weight" class="input" type="number" min="1" />
          </label>
        </div>
        <div v-if="!routeTargets.length" class="empty">先添加对话模型定义</div>
      </div>

      <table v-if="catalog.routes.length">
        <thead>
          <tr>
            <th>别名</th>
            <th>策略</th>
            <th>目标</th>
            <th>状态</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="route in catalog.routes" :key="route.id">
            <td><code>{{ route.alias }}</code></td>
            <td class="muted">{{ route.strategy === 'WEIGHTED' ? '权重优先' : '优先级降级' }}</td>
            <td class="muted">{{ targetLabel(route) }}</td>
            <td>
              <span class="tag" :class="route.enabled ? 'tag-ready' : 'tag-failed'">
                {{ route.enabled ? '启用' : '停用' }}
              </span>
            </td>
            <td class="right">
              <button class="btn btn-sm btn-danger" @click="removeRoute(route)">删除</button>
            </td>
          </tr>
        </tbody>
      </table>
      <div v-else class="empty">还没有路由，网关会回退到部署默认模型</div>
    </section>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ApiRequestError, del, get, post } from '@/api/client'
import type { ModelCatalog, ModelDefinition, ModelProvider, ModelRoute } from '@/api/types'

const catalog = ref<ModelCatalog>({ providers: [], definitions: [], routes: [] })
const error = ref('')
const notice = ref('')

const providerForm = reactive({ name: '', protocol: 'openai', baseUrl: '', apiKey: '' })
const definitionForm = reactive({
  providerId: '',
  modelKey: '',
  displayName: '',
  capability: 'CHAT',
  inputPricePerMillion: null as number | null,
  outputPricePerMillion: null as number | null
})
const routeForm = reactive({ alias: '', strategy: 'PRIORITY' })
const routeTargets = ref<
  { modelId: string; label: string; selected: boolean; priority: number; weight: number }[]
>([])

const savingProvider = ref(false)
const savingDefinition = ref(false)
const savingRoute = ref(false)

const chatDefinitions = computed(() =>
  catalog.value.definitions.filter((item) => item.capability === 'CHAT')
)

onMounted(load)

async function load() {
  error.value = ''
  try {
    catalog.value = await get<ModelCatalog>('/models/catalog')
    syncTargets()
  } catch (ex) {
    error.value = messageOf(ex, '加载模型目录失败')
  }
}

function syncTargets() {
  const existing = new Map(routeTargets.value.map((target) => [target.modelId, target]))
  routeTargets.value = chatDefinitions.value.map((definition) => {
    const previous = existing.get(definition.id)
    return {
      modelId: definition.id,
      label: `${definition.displayName || definition.modelKey}（${definition.providerName}）`,
      selected: previous?.selected ?? false,
      priority: previous?.priority ?? 1,
      weight: previous?.weight ?? 100
    }
  })
}

async function createProvider() {
  if (!providerForm.name.trim()) {
    error.value = '请填写供应商名称'
    return
  }
  savingProvider.value = true
  try {
    await post('/models/providers', {
      name: providerForm.name.trim(),
      protocol: providerForm.protocol,
      baseUrl: providerForm.baseUrl.trim() || null,
      apiKey: providerForm.apiKey.trim() || null
    })
    notice.value = `供应商「${providerForm.name}」已创建`
    providerForm.name = ''
    providerForm.baseUrl = ''
    providerForm.apiKey = ''
    await load()
  } catch (ex) {
    error.value = messageOf(ex, '创建供应商失败')
  } finally {
    savingProvider.value = false
  }
}

async function createDefinition() {
  if (!definitionForm.providerId || !definitionForm.modelKey.trim()) {
    error.value = '请选择供应商并填写模型名'
    return
  }
  savingDefinition.value = true
  try {
    await post('/models/definitions', {
      providerId: definitionForm.providerId,
      modelKey: definitionForm.modelKey.trim(),
      displayName: definitionForm.displayName.trim() || null,
      capability: definitionForm.capability,
      inputPricePerMillion: definitionForm.inputPricePerMillion,
      outputPricePerMillion: definitionForm.outputPricePerMillion
    })
    notice.value = `模型「${definitionForm.modelKey}」已添加`
    definitionForm.modelKey = ''
    definitionForm.displayName = ''
    await load()
  } catch (ex) {
    error.value = messageOf(ex, '添加模型失败')
  } finally {
    savingDefinition.value = false
  }
}

async function createRoute() {
  const targets = routeTargets.value.filter((target) => target.selected)
  if (!routeForm.alias.trim()) {
    error.value = '请填写路由别名'
    return
  }
  if (!targets.length) {
    error.value = '至少选择一个模型目标'
    return
  }
  savingRoute.value = true
  try {
    await post('/models/routes', {
      alias: routeForm.alias.trim(),
      strategy: routeForm.strategy,
      targets: targets.map((target) => ({
        modelId: target.modelId,
        priority: target.priority || 1,
        weight: target.weight || 100
      }))
    })
    notice.value = `路由「${routeForm.alias}」已创建`
    routeForm.alias = ''
    routeTargets.value.forEach((target) => (target.selected = false))
    await load()
  } catch (ex) {
    error.value = messageOf(ex, '创建路由失败')
  } finally {
    savingRoute.value = false
  }
}

async function removeProvider(provider: ModelProvider) {
  await remove(`/models/providers/${provider.id}`, `供应商「${provider.name}」已删除`)
}

async function removeDefinition(definition: ModelDefinition) {
  await remove(`/models/definitions/${definition.id}`, `模型「${definition.modelKey}」已删除`)
}

async function removeRoute(route: ModelRoute) {
  await remove(`/models/routes/${route.id}`, `路由「${route.alias}」已删除`)
}

async function remove(path: string, successText: string) {
  error.value = ''
  try {
    await del(path)
    notice.value = successText
    await load()
  } catch (ex) {
    error.value = messageOf(ex, '删除失败')
  }
}

function targetLabel(route: ModelRoute) {
  return route.targets
    .map((target) => {
      const definition = catalog.value.definitions.find((item) => item.id === target.modelId)
      return definition ? definition.displayName || definition.modelKey : '已删除模型'
    })
    .join(' → ')
}

function priceLabel(definition: ModelDefinition) {
  const input = definition.inputPricePerMillion ?? 0
  const output = definition.outputPricePerMillion ?? 0
  if (!input && !output) {
    return '未配置'
  }
  return `${input} / ${output}`
}

function messageOf(ex: unknown, fallback: string) {
  return ex instanceof ApiRequestError ? ex.message : fallback
}
</script>

<style scoped>
.head {
  display: flex;
  align-items: baseline;
  gap: 10px;
}

.section-title {
  margin: 0 0 14px;
  font-size: 15px;
  font-weight: 600;
}

.hint {
  font-size: 12px;
  color: var(--text-muted);
}

section.card {
  margin-bottom: 16px;
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 10px;
  margin-bottom: 16px;
}

.form-grid .btn {
  justify-self: start;
  height: 38px;
}

table {
  margin-top: 8px;
}

.right {
  text-align: right;
}

.muted {
  color: var(--text-muted);
}

.targets {
  border: 1px dashed var(--border);
  border-radius: var(--radius-sm);
  padding: 12px;
  margin-bottom: 16px;
}

.targets-head {
  display: flex;
  align-items: baseline;
  gap: 10px;
  margin-bottom: 10px;
  font-size: 13px;
}

.target-row {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 6px 0;
}

.check {
  display: flex;
  align-items: center;
  gap: 8px;
  flex: 1;
  font-size: 13px;
}

.mini-field {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--text-muted);
}

.mini-field .input {
  width: 76px;
}

code {
  font-size: 12.5px;
  background: #f1f5fb;
  padding: 1px 6px;
  border-radius: 4px;
}

@media (max-width: 860px) {
  .form-grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .target-row {
    flex-wrap: wrap;
  }
}
</style>
