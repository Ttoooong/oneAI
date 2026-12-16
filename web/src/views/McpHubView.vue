<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">MCP Hub</h1>
        <p class="page-sub">注册 MCP 服务器后即可发现其工具，并直接试调用；Agent 与工作流也能引用这些工具。</p>
      </div>
      <div class="row">
        <button class="btn" :disabled="healthChecking" @click="healthCheck">
          {{ healthChecking ? '检查中...' : '健康检查' }}
        </button>
        <button class="btn btn-primary" @click="creating = !creating">注册服务器</button>
      </div>
    </div>

    <div v-if="error" class="alert alert-error">{{ error }}</div>
    <div v-if="tip" class="alert alert-success">{{ tip }}</div>

    <div v-if="creating" class="card card-pad create-panel">
      <div class="row row-wrap">
        <input v-model="draftName" class="input" placeholder="名称，例如 内置工具集" style="max-width: 220px" />
        <input v-model="draftEndpoint" class="input" placeholder="http://localhost:8080/mcp" style="max-width: 340px" />
        <select v-model="draftTransport" class="select" style="max-width: 120px">
          <option value="HTTP">HTTP</option>
          <option value="SSE">SSE</option>
        </select>
        <button class="btn btn-primary" :disabled="busy || !draftName.trim() || !draftEndpoint.trim()" @click="create">
          注册并发现工具
        </button>
        <button class="btn" @click="creating = false">取消</button>
      </div>
      <div class="muted mt-16">
        oneAI 自带一个内置 MCP 服务器：<code>http://localhost:8080/mcp</code>，提供计算、时间、UUID、文本统计、JSON 格式化五个工具，可直接注册验证链路。
      </div>
    </div>

    <div v-if="loading" class="empty"><span class="spinner" /> 加载中</div>
    <div v-else-if="!servers.length" class="card empty">还没有 MCP 服务器，点击右上角注册一个。</div>
    <div v-else class="server-list">
      <div v-for="server in servers" :key="server.id" class="card card-pad">
        <div class="row row-wrap">
          <span class="server-name">{{ server.name }}</span>
          <span class="tag" :class="statusTag(server.status)">{{ statusLabel(server.status) }}</span>
          <span v-if="!server.enabled" class="tag">已停用</span>
          <span class="space" />
          <span class="muted mono">{{ server.endpoint }}</span>
        </div>
        <div class="row row-wrap meta">
          <span class="muted">最近检查：{{ server.lastCheckedAt ? formatTime(server.lastCheckedAt) : '未检查' }}</span>
          <span v-if="server.consecutiveFailures" class="tag tag-failed">
            连续失败 {{ server.consecutiveFailures }} 次
          </span>
        </div>
        <div v-if="server.lastError" class="alert alert-error mt-16">{{ server.lastError }}</div>

        <div class="tool-list">
          <button v-for="tool in server.tools" :key="tool.name" class="tool" @click="openTool(server, tool)">
            <span class="tool-name">{{ tool.name }}</span>
            <span class="tool-desc">{{ tool.description }}</span>
          </button>
          <div v-if="!server.tools.length" class="muted">未发现工具，可尝试刷新。</div>
        </div>

        <div class="row mt-16">
          <button class="btn btn-sm" :disabled="busy" @click="refresh(server)">刷新工具</button>
          <button class="btn btn-sm" @click="toggleEnabled(server)">{{ server.enabled ? '停用' : '启用' }}</button>
          <button class="btn btn-sm btn-danger" @click="remove(server)">删除</button>
        </div>
      </div>
    </div>

    <div v-if="activeTool" class="card card-pad call-panel">
      <div class="row">
        <div class="inspector-title">试调用：{{ activeServer?.name }} / {{ activeTool.tool.name }}</div>
        <span class="space" />
        <button class="btn btn-sm" @click="activeTool = null">关闭</button>
      </div>
      <div class="muted">{{ activeTool.tool.description }}</div>
      <div class="field mt-16">
        <label>参数（JSON）</label>
        <textarea v-model="toolArguments" class="textarea mono" rows="4" />
      </div>
      <div class="row">
        <button class="btn btn-primary" :disabled="calling" @click="callTool">
          <span v-if="calling" class="spinner" /><span v-else>调用工具</span>
        </button>
      </div>
      <div v-if="toolResult" class="code-block mt-16">{{ toolResult }}</div>
    </div>

    <section class="card card-pad quota-panel">
      <div class="row">
        <h2 class="section-title">工具配额</h2>
        <span class="space" />
        <span class="muted">按分钟限制工具 / 技能调用，超限返回 429</span>
      </div>
      <div class="row row-wrap mt-16">
        <select v-model="quotaDraft.scope" class="select" style="max-width: 120px">
          <option value="TOOL">工具</option>
          <option value="SKILL">技能</option>
        </select>
        <input v-model="quotaDraft.target" class="input" style="max-width: 200px"
          placeholder="工具/技能名，* 表示全部" />
        <input v-model.number="quotaDraft.limit" class="input" type="number" min="1"
          style="max-width: 130px" placeholder="次 / 分钟" />
        <button class="btn btn-primary" :disabled="quotaBusy || !quotaDraft.target.trim() || !quotaDraft.limit"
          @click="createQuota">添加策略</button>
      </div>
      <table v-if="quotas.length">
        <thead>
          <tr>
            <th>维度</th>
            <th>目标</th>
            <th>限制</th>
            <th>状态</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="policy in quotas" :key="policy.id">
            <td>{{ policy.scope === 'SKILL' ? '技能' : '工具' }}</td>
            <td><code>{{ policy.target }}</code></td>
            <td>{{ policy.limitPerMinute }} 次 / 分钟</td>
            <td>
              <span class="tag" :class="policy.enabled ? 'tag-ready' : 'tag-failed'">
                {{ policy.enabled ? '启用' : '停用' }}
              </span>
            </td>
            <td class="right">
              <button class="btn btn-sm btn-danger" @click="removeQuota(policy)">删除</button>
            </td>
          </tr>
        </tbody>
      </table>
      <div v-else class="empty">未配置配额，默认不限制</div>
    </section>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { studioApi } from '@/api/studio'
import type { McpServer, McpTool, QuotaPolicy } from '@/api/types'

const servers = ref<McpServer[]>([])
const quotas = ref<QuotaPolicy[]>([])
const loading = ref(true)
const busy = ref(false)
const calling = ref(false)
const healthChecking = ref(false)
const quotaBusy = ref(false)
const error = ref('')
const tip = ref('')

const creating = ref(false)
const draftName = ref('')
const draftEndpoint = ref('http://localhost:8080/mcp')
const draftTransport = ref('HTTP')

const quotaDraft = reactive({ scope: 'TOOL', target: '', limit: 60 })

const activeServer = ref<McpServer | null>(null)
const activeTool = ref<{ tool: McpTool } | null>(null)
const toolArguments = ref('{}')
const toolResult = ref('')

async function load() {
  loading.value = true
  error.value = ''
  try {
    const [serverList, quotaList] = await Promise.all([
      studioApi.mcpServers(),
      studioApi.quotas()
    ])
    servers.value = serverList
    quotas.value = quotaList
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    loading.value = false
  }
}

async function healthCheck() {
  healthChecking.value = true
  error.value = ''
  try {
    servers.value = await studioApi.mcpHealth()
    tip.value = '健康检查完成'
    window.setTimeout(() => {
      tip.value = ''
    }, 2000)
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    healthChecking.value = false
  }
}

async function createQuota() {
  quotaBusy.value = true
  error.value = ''
  try {
    const policy = await studioApi.createQuota({
      scope: quotaDraft.scope,
      target: quotaDraft.target.trim(),
      limitPerMinute: quotaDraft.limit
    })
    quotas.value = [policy, ...quotas.value]
    quotaDraft.target = ''
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    quotaBusy.value = false
  }
}

async function removeQuota(policy: QuotaPolicy) {
  try {
    await studioApi.deleteQuota(policy.id)
    quotas.value = quotas.value.filter((item) => item.id !== policy.id)
  } catch (err) {
    error.value = (err as Error).message
  }
}

function formatTime(value: string) {
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '—' : date.toLocaleString('zh-CN')
}

async function create() {
  busy.value = true
  error.value = ''
  try {
    const server = await studioApi.createMcpServer({
      name: draftName.value.trim(),
      endpoint: draftEndpoint.value.trim(),
      transport: draftTransport.value
    })
    servers.value = [server, ...servers.value]
    creating.value = false
    draftName.value = ''
    tip.value = server.status === 'CONNECTED'
      ? `已连接，发现 ${server.tools.length} 个工具`
      : `注册成功但连接失败：${server.lastError || '请检查地址'}`
    window.setTimeout(() => {
      tip.value = ''
    }, 3000)
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    busy.value = false
  }
}

function replace(server: McpServer) {
  servers.value = servers.value.map((item) => (item.id === server.id ? server : item))
}

async function refresh(server: McpServer) {
  busy.value = true
  error.value = ''
  try {
    replace(await studioApi.refreshMcpServer(server.id))
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    busy.value = false
  }
}

async function toggleEnabled(server: McpServer) {
  try {
    replace(await studioApi.toggleMcpServer(server.id, !server.enabled))
  } catch (err) {
    error.value = (err as Error).message
  }
}

async function remove(server: McpServer) {
  if (!window.confirm(`确定删除 MCP 服务器「${server.name}」？`)) {
    return
  }
  try {
    await studioApi.deleteMcpServer(server.id)
    servers.value = servers.value.filter((item) => item.id !== server.id)
  } catch (err) {
    error.value = (err as Error).message
  }
}

function openTool(server: McpServer, tool: McpTool) {
  activeServer.value = server
  activeTool.value = { tool }
  toolResult.value = ''
  toolArguments.value = JSON.stringify(defaultArguments(tool), null, 2)
}

function defaultArguments(tool: McpTool) {
  const properties = tool.inputSchema?.properties || {}
  const result: Record<string, string> = {}
  Object.keys(properties).forEach((key) => {
    result[key] = ''
  })
  return result
}

async function callTool() {
  if (!activeServer.value || !activeTool.value) {
    return
  }
  calling.value = true
  error.value = ''
  toolResult.value = ''
  try {
    let args: Record<string, unknown> = {}
    try {
      args = toolArguments.value.trim() ? JSON.parse(toolArguments.value) : {}
    } catch {
      throw new Error('参数不是合法 JSON')
    }
    const response = await studioApi.callMcpTool(activeServer.value.id, activeTool.value.tool.name, args)
    toolResult.value = response.content
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    calling.value = false
  }
}

function statusLabel(status: string) {
  if (status === 'CONNECTED') return '已连接'
  if (status === 'ERROR') return '连接失败'
  return '未知'
}

function statusTag(status: string) {
  if (status === 'CONNECTED') return 'tag-ready'
  if (status === 'ERROR') return 'tag-failed'
  return ''
}

onMounted(load)
</script>

<style scoped>
.create-panel {
  margin-bottom: 18px;
}

.server-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.server-name {
  font-weight: 600;
}

.tool-list {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(240px, 1fr));
  gap: 8px;
  margin-top: 14px;
}

.tool {
  text-align: left;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: var(--surface-muted);
  padding: 8px 10px;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.tool:hover {
  border-color: var(--primary);
}

.tool-name {
  font-size: 13px;
  font-weight: 600;
  color: var(--primary);
}

.tool-desc {
  font-size: 12px;
  color: var(--text-muted);
}

.call-panel {
  margin-top: 18px;
}

.inspector-title {
  font-size: 14px;
  font-weight: 600;
}

.meta {
  margin-top: 8px;
  gap: 10px;
  font-size: 12px;
}

.quota-panel {
  margin-top: 18px;
}

.quota-panel .section-title {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
}

.quota-panel table {
  margin-top: 14px;
}

.right {
  text-align: right;
}

code {
  font-size: 12.5px;
  background: #f1f5fb;
  padding: 1px 6px;
  border-radius: 4px;
}
</style>
