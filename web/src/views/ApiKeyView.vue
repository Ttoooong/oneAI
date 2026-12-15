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
      </div>
      <p class="usage-since">统计区间：近 {{ windowDays }} 天</p>
    </section>

    <section class="card card-pad">
      <div class="keys-head">
        <h2 class="section-title">API Key</h2>
        <button class="btn btn-primary" @click="showCreate = !showCreate">新建 Key</button>
      </div>

      <div v-if="showCreate" class="create-panel">
        <div class="create-row">
          <input v-model="newName" class="input" maxlength="64" placeholder="Key 名称，例如：生产环境" />
          <input v-model.number="expireDays" class="input days" type="number" min="0" placeholder="有效天数（可选）" />
          <button class="btn btn-primary" :disabled="!newName.trim() || creating" @click="create">
            {{ creating ? '创建中...' : '创建' }}
          </button>
        </div>
        <div class="scopes">
          <span class="muted">作用域：</span>
          <label v-for="scope in scopeOptions" :key="scope.value" class="scope">
            <input v-model="newScopes" type="checkbox" :value="scope.value" />
            <span>{{ scope.label }}</span>
          </label>
          <span class="muted">不选表示不限制</span>
        </div>
      </div>

      <table v-if="keys.length">
        <thead>
          <tr>
            <th>名称</th>
            <th>前缀</th>
            <th>作用域</th>
            <th>状态</th>
            <th>创建时间</th>
            <th>最近使用</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="key in keys" :key="key.id">
            <td>{{ key.name }}</td>
            <td><code>{{ key.prefix }}…</code></td>
            <td>
              <span v-if="!key.scopes.length" class="tag">全部</span>
              <span v-for="scope in key.scopes" :key="scope" class="tag tag-scope">{{ scopeLabel(scope) }}</span>
            </td>
            <td>
              <span v-if="!key.enabled" class="tag tag-failed">已吊销</span>
              <span v-else-if="expired(key)" class="tag tag-failed">已过期</span>
              <span v-else class="tag tag-ready">启用</span>
              <div v-if="key.expiresAt" class="muted small">至 {{ formatTime(key.expiresAt) }}</div>
            </td>
            <td class="muted">{{ formatTime(key.createdAt) }}</td>
            <td class="muted">{{ key.lastUsedAt ? formatTime(key.lastUsedAt) : '从未使用' }}</td>
            <td>
              <button v-if="key.enabled" class="btn btn-sm" @click="rotate(key)">轮换</button>
              <button v-if="key.enabled" class="btn btn-sm btn-danger" @click="revoke(key)">吊销</button>
              <span v-else class="muted">—</span>
            </td>
          </tr>
        </tbody>
      </table>
      <div v-else class="empty">还没有 API Key</div>

      <div v-if="plainKey" class="alert alert-info key-reveal">
        <strong>请立即保存该密钥，它不会再次显示：</strong>
        <code class="plain">{{ plainKey }}</code>
      </div>

      <div class="openai-hint mt-16">
        <div class="muted">OpenAI 兼容调用（把密钥填入 Authorization）：</div>
        <pre class="code-block">curl {{ origin }}/v1/chat/completions \
  -H "Authorization: Bearer $ONEAI_API_KEY" \
  -H "Content-Type: application/json" \
  -d '{"model":"gpt-4o-mini","messages":[{"role":"user","content":"你好"}]}'

# 模型列表
curl {{ origin }}/v1/models -H "Authorization: Bearer $ONEAI_API_KEY"</pre>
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
          </tr>
        </thead>
        <tbody>
          <tr v-for="item in items" :key="item.id">
            <td class="muted">{{ formatTime(item.createdAt) }}</td>
            <td>{{ item.kind === 'CHAT' ? '对话' : '向量化' }}</td>
            <td class="muted">{{ item.model }}</td>
            <td>{{ item.promptTokens }}</td>
            <td>{{ item.completionTokens }}</td>
          </tr>
        </tbody>
      </table>
      <div v-else class="empty">暂无用量记录</div>
    </section>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ApiRequestError, get, post } from '@/api/client'
import type { ApiKeyView, CreatedApiKey, UsageResponse } from '@/api/types'

const keys = ref<ApiKeyView[]>([])
const items = ref<UsageResponse['items']>([])
const summary = ref<UsageResponse['summary']>({
  promptTokens: 0,
  completionTokens: 0,
  totalTokens: 0,
  requestCount: 0,
  since: ''
})
const windowDays = ref(30)
const showCreate = ref(false)
const newName = ref('')
const newScopes = ref<string[]>([])
const expireDays = ref<number | null>(null)
const creating = ref(false)
const plainKey = ref('')
const origin = typeof window === 'undefined' ? '' : window.location.origin
const error = ref('')
const notice = ref('')

const scopeOptions = [
  { value: 'chat', label: '对话' },
  { value: 'kb', label: '知识库' },
  { value: 'studio', label: '应用编排' },
  { value: 'admin', label: '管理' }
]

const usage = computed(() => summary.value)

onMounted(load)

async function load() {
  error.value = ''
  try {
    const [keyList, usageData] = await Promise.all([
      get<ApiKeyView[]>('/api-keys'),
      get<UsageResponse>(`/usage?windowDays=${windowDays.value}`)
    ])
    keys.value = keyList
    items.value = usageData.items
    summary.value = usageData.summary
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
    const expiresAt = expireDays.value && expireDays.value > 0
      ? new Date(Date.now() + expireDays.value * 86_400_000).toISOString()
      : undefined
    const created = await post<CreatedApiKey>('/api-keys', {
      name: newName.value.trim(),
      scopes: newScopes.value,
      expiresAt
    })
    plainKey.value = created.plainKey
    newName.value = ''
    newScopes.value = []
    expireDays.value = null
    showCreate.value = false
    notice.value = `API Key「${created.name}」创建成功`
    await load()
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '创建失败'
  } finally {
    creating.value = false
  }
}

async function revoke(key: ApiKeyView) {
  if (!window.confirm(`确定吊销「${key.name}」？吊销后使用该密钥的调用会立即失败。`)) {
    return
  }
  error.value = ''
  try {
    await post<void>(`/api-keys/${key.id}/revoke`)
    notice.value = `API Key「${key.name}」已吊销`
    await load()
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '吊销失败'
  }
}

async function rotate(key: ApiKeyView) {
  if (!window.confirm(`确定轮换「${key.name}」？旧密钥会立即失效。`)) {
    return
  }
  error.value = ''
  try {
    const created = await post<CreatedApiKey>(`/api-keys/${key.id}/rotate`)
    plainKey.value = created.plainKey
    notice.value = `已生成新密钥，旧密钥已失效`
    await load()
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '轮换失败'
  }
}

function scopeLabel(scope: string) {
  return scopeOptions.find((option) => option.value === scope)?.label || scope
}

function expired(key: ApiKeyView) {
  return Boolean(key.expiresAt && new Date(key.expiresAt).getTime() < Date.now())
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
  grid-template-columns: repeat(4, 1fr);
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
  margin-bottom: 10px;
}

.create-row .days {
  max-width: 160px;
}

.scopes {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 14px;
  font-size: 13px;
}

.scope {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}

.tag-scope {
  margin-right: 4px;
  background: #eef2ff;
  color: #3730a3;
}

.small {
  font-size: 11px;
}

.key-reveal {
  margin-top: 14px;
  margin-bottom: 0;
}

.plain {
  display: block;
  margin-top: 6px;
  padding: 8px 10px;
  background: #fff;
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
