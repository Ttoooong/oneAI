<template>
  <div>
    <h1 class="page-title">API Key 与用量</h1>
    <p class="page-sub">API Key 用于服务端调用，密钥仅在创建时显示一次</p>

    <div v-if="error" class="alert alert-error">{{ error }}</div>
    <div v-if="notice" class="alert alert-success">{{ notice }}</div>

    <section class="card card-pad usage">
      <h2 class="section-title">用量概览</h2>
      <div class="usage-grid">
        <div class="usage-item">
          <div class="usage-label">总 token</div>
          <div class="usage-value">{{ summary.totalTokens.toLocaleString() }}</div>
        </div>
        <div class="usage-item">
          <div class="usage-label">输入 token</div>
          <div class="usage-value">{{ summary.promptTokens.toLocaleString() }}</div>
        </div>
        <div class="usage-item">
          <div class="usage-label">输出 token</div>
          <div class="usage-value">{{ summary.completionTokens.toLocaleString() }}</div>
        </div>
        <div class="usage-item">
          <div class="usage-label">请求数</div>
          <div class="usage-value">{{ summary.requestCount.toLocaleString() }}</div>
        </div>
        <div class="usage-item">
          <div class="usage-label">总成本</div>
          <div class="usage-value">{{ summary.totalCost.toFixed(6) }}</div>
        </div>
      </div>
      <p class="usage-since">
        统计区间：近 {{ windowDays }} 天 · 其中 {{ summary.estimatedCount }} 次 token 为本地估算
      </p>
    </section>

    <section class="card card-pad">
      <div class="keys-head">
        <h2 class="section-title">API Key</h2>
        <button class="btn btn-primary" @click="showCreate = !showCreate">新建 Key</button>
      </div>

      <div v-if="showCreate" class="create-row">
        <input v-model="newName" class="input" maxlength="64" placeholder="Key 名称，例如：生产环境" />
        <button class="btn btn-primary" :disabled="!newName.trim() || creating" @click="create">
          {{ creating ? '创建中...' : '创建' }}
        </button>
      </div>

      <table v-if="keys.length">
        <thead>
          <tr>
            <th>名称</th>
            <th>前缀</th>
            <th>创建时间</th>
            <th>最近使用</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="key in keys" :key="key.id">
            <td>{{ key.name }}</td>
            <td><code>{{ key.prefix }}…</code></td>
            <td class="muted">{{ formatTime(key.createdAt) }}</td>
            <td class="muted">{{ key.lastUsedAt ? formatTime(key.lastUsedAt) : '从未使用' }}</td>
          </tr>
        </tbody>
      </table>
      <div v-else class="empty">还没有 API Key</div>

      <div v-if="plainKey" class="alert alert-info key-reveal">
        <strong>请立即保存该密钥，它不会再次显示：</strong>
        <code class="plain">{{ plainKey }}</code>
      </div>
    </section>

    <section class="card card-pad">
      <h2 class="section-title">OpenAI 兼容调用</h2>
      <p class="muted">
        使用 API Key 作为 Bearer Token，可以直接对接 OpenAI 官方 SDK；模型名固定为
        <code>oneai-chat</code>，流式返回标准 <code>data: ...</code> 与 <code>[DONE]</code>。
      </p>
      <pre class="code-block">{{ curlExample }}</pre>
      <div class="row">
        <button class="btn btn-sm" @click="copyCurl">复制 curl</button>
        <span class="muted">POST {{ baseUrl }}/v1/chat/completions</span>
      </div>
    </section>

    <section class="card card-pad">
      <h2 class="section-title">用量明细</h2>
      <table v-if="items.length">
        <thead>
          <tr>
            <th>时间</th>
            <th>类型</th>
            <th>模型</th>
            <th>输入</th>
            <th>输出</th>
            <th>成本</th>
            <th>来源</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="item in items" :key="item.id">
            <td class="muted">{{ formatTime(item.createdAt) }}</td>
            <td>{{ kindLabel(item.kind) }}</td>
            <td class="muted">{{ item.model }}</td>
            <td>{{ item.promptTokens }}</td>
            <td>{{ item.completionTokens }}</td>
            <td>{{ Number(item.cost || 0).toFixed(6) }}</td>
            <td>
              <span class="tag" :class="item.estimated ? '' : 'tag-ready'">
                {{ item.estimated ? '估算' : '上游' }}
              </span>
            </td>
          </tr>
        </tbody>
      </table>
      <div v-else class="empty">暂无用量记录</div>
    </section>

    <section class="card card-pad">
      <div class="row">
        <h2 class="section-title">按模型账单</h2>
        <span class="space" />
        <span class="muted">近 {{ windowDays }} 天累计成本 {{ Number(billing.totalCost || 0).toFixed(6) }}</span>
      </div>
      <table v-if="billing.byModel.length">
        <thead>
          <tr>
            <th>模型</th>
            <th>请求数</th>
            <th>输入 token</th>
            <th>输出 token</th>
            <th>成本</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="bill in billing.byModel" :key="bill.model">
            <td>{{ bill.model }}</td>
            <td>{{ bill.requests }}</td>
            <td>{{ bill.promptTokens }}</td>
            <td>{{ bill.completionTokens }}</td>
            <td>{{ Number(bill.cost || 0).toFixed(6) }}</td>
          </tr>
        </tbody>
      </table>
      <div v-else class="empty">暂无账单数据</div>
    </section>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ApiRequestError, get, post } from '@/api/client'
import type { ApiKeyView, BillingSummary, CreatedApiKey, UsageResponse } from '@/api/types'

const keys = ref<ApiKeyView[]>([])
const items = ref<UsageResponse['items']>([])
const summary = ref<UsageResponse['summary']>({
  promptTokens: 0,
  completionTokens: 0,
  totalTokens: 0,
  requestCount: 0,
  totalCost: 0,
  estimatedCount: 0,
  since: ''
})
const windowDays = ref(30)
const billing = ref<BillingSummary>({
  since: '',
  totalCost: 0,
  totalTokens: 0,
  requests: 0,
  estimatedCount: 0,
  byModel: [],
  byDay: []
})
const showCreate = ref(false)
const newName = ref('')
const creating = ref(false)
const plainKey = ref('')
const error = ref('')
const notice = ref('')

const usage = computed(() => summary.value)
const baseUrl = typeof window === 'undefined' ? '' : window.location.origin
const curlExample = computed(
  () => `curl ${baseUrl}/v1/chat/completions \\
  -H "Authorization: Bearer <你的 API Key>" \\
  -H "Content-Type: application/json" \\
  -d '{
    "model": "oneai-chat",
    "stream": true,
    "messages": [{"role": "user", "content": "你好"}]
  }'`
)

async function copyCurl() {
  try {
    await navigator.clipboard.writeText(curlExample.value)
    notice.value = 'curl 示例已复制'
  } catch {
    error.value = '复制失败，请手动选择文本'
  }
}

function kindLabel(kind: string) {
  if (kind === 'CHAT') {
    return '对话'
  }
  if (kind === 'AGENT') {
    return 'Agent'
  }
  if (kind === 'OPENAI') {
    return 'OpenAI 兼容'
  }
  return '向量化'
}

onMounted(load)

async function load() {
  error.value = ''
  try {
    const [keyList, usageData, billingData] = await Promise.all([
      get<ApiKeyView[]>('/api-keys'),
      get<UsageResponse>(`/usage?windowDays=${windowDays.value}`),
      get<BillingSummary>(`/billing/summary?windowDays=${windowDays.value}`)
    ])
    keys.value = keyList
    items.value = usageData.items
    summary.value = usageData.summary
    billing.value = billingData
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '加载失败'
  }
}

async function create() {
  if (!newName.value.trim()) {
    return
  }
  creating.value = true
  error.value = ''
  try {
    const created = await post<CreatedApiKey>('/api-keys', { name: newName.value.trim() })
    plainKey.value = created.plainKey
    newName.value = ''
    showCreate.value = false
    notice.value = `API Key「${created.name}」创建成功`
    await load()
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '创建失败'
  } finally {
    creating.value = false
  }
}

function formatTime(value: string) {
  if (!value) {
    return '—'
  }
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '—' : date.toLocaleString('zh-CN')
}
</script>

<style scoped>
.section-title {
  margin: 0 0 14px;
  font-size: 15px;
  font-weight: 600;
}

.usage-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
  gap: 12px;
}

.usage-item {
  border: 1px solid var(--border);
  border-radius: 8px;
  padding: 12px 14px;
}

.usage-label {
  font-size: 12px;
  color: var(--text-muted);
}

.usage-value {
  font-size: 22px;
  font-weight: 600;
  margin-top: 2px;
}

.usage-since {
  margin: 12px 0 0;
  font-size: 12px;
  color: var(--text-muted);
}

section.card {
  margin-bottom: 16px;
}

.keys-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 14px;
}

.keys-head .section-title {
  margin: 0;
}

.create-row {
  display: flex;
  gap: 10px;
  margin-bottom: 14px;
}

.key-reveal {
  margin-top: 14px;
  margin-bottom: 0;
}

.plain {
  display: block;
  margin-top: 6px;
  padding: 8px 10px;
  background: var(--surface);
  border: 1px solid var(--border);
  border-radius: 6px;
  word-break: break-all;
}

.muted {
  color: var(--text-muted);
}

@media (max-width: 860px) {
  .usage-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}
</style>
