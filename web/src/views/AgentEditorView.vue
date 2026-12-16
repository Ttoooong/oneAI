<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">{{ name || 'Agent 配置' }}</h1>
        <p class="page-sub">左侧保存后立即生效，右侧可直接预览对话效果。</p>
      </div>
      <div class="row">
        <RouterLink to="/agents" class="btn btn-sm">返回</RouterLink>
        <button class="btn btn-sm btn-primary" :disabled="saving" @click="save">
          <span v-if="saving" class="spinner" /><span v-else>保存配置</span>
        </button>
      </div>
    </div>

    <div v-if="error" class="alert alert-error">{{ error }}</div>
    <div v-if="savedTip" class="alert alert-success">{{ savedTip }}</div>

    <div class="agent-layout">
      <div class="card card-pad">
        <div class="field">
          <label>名称</label>
          <input v-model="name" class="input" />
        </div>
        <div class="field">
          <label>系统提示词</label>
          <textarea v-model="systemPrompt" class="textarea" rows="6" />
        </div>
        <div class="field">
          <label>绑定知识库</label>
          <div v-if="!knowledgeBases.length" class="muted">还没有知识库，可先到知识库平台创建。</div>
          <label v-for="kb in knowledgeBases" :key="kb.id" class="check-row">
            <input type="checkbox" :checked="kbIds.includes(kb.id)" @change="toggle(kbIds, kb.id)" />
            {{ kb.name }}
          </label>
        </div>
        <div class="field">
          <label>启用技能</label>
          <div v-if="!skills.length" class="muted">暂无可选技能。</div>
          <label v-for="skill in skills" :key="skill.id" class="check-row">
            <input type="checkbox" :checked="skillIds.includes(skill.id)" @change="toggle(skillIds, skill.id)" />
            {{ skill.name }}
            <span class="muted">· {{ skill.category }}</span>
          </label>
        </div>
        <div class="field">
          <label>挂载 MCP 服务器</label>
          <div v-if="!mcpServers.length" class="muted">
            还没有 MCP 服务器，可先到 MCP Hub 注册（内置工具集地址：<code>/mcp</code>）。
          </div>
          <label v-for="server in mcpServers" :key="server.id" class="check-row">
            <input type="checkbox" :checked="mcpIds.includes(server.id)" @change="toggle(mcpIds, server.id)" />
            {{ server.name }}
            <span class="muted">· {{ server.tools.length }} 个工具</span>
          </label>
        </div>
        <div class="field">
          <label>应用变量</label>
          <div v-for="(item, index) in variables" :key="index" class="var-row">
            <input v-model="item.name" class="input" placeholder="变量名，如 tone" />
            <input v-model="item.defaultValue" class="input" placeholder="默认值" />
            <input v-model="item.description" class="input" placeholder="说明（可选）" />
            <button class="btn btn-sm btn-danger" @click="variables.splice(index, 1)">删除</button>
          </div>
          <button class="btn btn-sm" @click="addVariable">添加变量</button>
          <p class="hint">提示词里用 <code>{{ variableSyntax }}</code> 引用，对话请求可覆盖默认值。</p>
        </div>
        <div class="field">
          <label>工具调用模式</label>
          <select v-model="toolMode" class="select">
            <option value="MANUAL">手动：/tool、/plugin 指令</option>
            <option value="AUTO">自动：模型自主选择工具</option>
          </select>
          <p class="hint">自动模式先让模型输出一次工具计划，由服务端执行后再回答。</p>
        </div>
        <div class="field">
          <label>绑定插件</label>
          <div v-if="!plugins.length" class="muted">还没有插件，可先到插件市场创建。</div>
          <label v-for="plugin in plugins" :key="plugin.id" class="check-row">
            <input type="checkbox" :checked="pluginIds.includes(plugin.id)" @change="toggle(pluginIds, plugin.id)" />
            {{ plugin.name }}
            <span class="muted">· {{ plugin.method }}</span>
          </label>
        </div>
        <div class="muted">
          已启用真实工具调用（服务端 <code>oneai.ai.provider=spring-ai</code>）时，模型会自行决定是否调用工具，
          每一步都会记录在运行轨迹里；未启用时可用 <code>/tool 工具名 {"参数":"值"}</code> 或
          <code>/plugin 插件名 {"参数":"值"}</code> 手动触发。
        </div>
      </div>

      <div class="card preview">
        <div class="preview-head">
          <span>预览对话</span>
          <span class="space" />
          <button class="btn btn-sm" :disabled="streaming" @click="clearChat">清空</button>
        </div>
        <div class="messages">
          <div v-if="!messages.length" class="empty">发送一条消息试试，例如「介绍一下你自己」。</div>
          <div v-for="(message, index) in messages" :key="index" class="msg" :class="message.role">
            <div class="msg-role">{{ message.role === 'user' ? '我' : 'Agent' }}</div>
            <div v-if="message.steps?.length" class="traces">
              <div
                v-for="step in message.steps"
                :key="step.seq"
                class="trace"
                :class="{ fail: step.ok === false }"
              >
                <span class="trace-seq">{{ step.seq }}</span>
                <span class="trace-name">
                  {{ step.type === 'ANSWER' ? '生成回答' : step.type === 'THOUGHT' ? '思考' : step.name || '工具' }}
                </span>
                <span v-if="step.arguments" class="trace-args">{{ step.arguments }}</span>
                <span v-if="step.latencyMs" class="trace-meta">{{ step.latencyMs }} ms</span>
                <span v-if="step.ok === false" class="trace-fail">失败</span>
              </div>
            </div>
            <div class="msg-body">{{ message.content || (streaming ? '…' : '') }}</div>
            <div v-if="message.citations?.length" class="cites">
              <div v-for="(cite, i) in message.citations" :key="i" class="cite">
                [{{ i + 1 }}] {{ cite.documentName }}
                <span v-if="cite.pageNo">（第 {{ cite.pageNo }} 页）</span>
                · {{ cite.snippet }}
              </div>
            </div>
          </div>
        </div>
        <div class="composer">
          <textarea
            v-model="draft"
            class="textarea"
            rows="2"
            placeholder="输入问题，Ctrl+Enter 发送"
            @keydown.ctrl.enter.prevent="send"
          />
          <button class="btn btn-primary" :disabled="streaming || !draft.trim()" @click="send">
            <span v-if="streaming" class="spinner" /><span v-else>发送</span>
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import { get, getToken } from '@/api/client'
import { pluginApi } from '@/api/apps'
import { studioApi } from '@/api/studio'
import { streamChat } from '@/api/sse'
import type { AgentTraceStep } from '@/api/sse'
import type { Citation, KbView, McpServer, Plugin, Skill, StudioApp } from '@/api/types'

interface PreviewMessage {
  role: 'user' | 'assistant'
  content: string
  citations?: Citation[]
  steps?: AgentTraceStep[]
}

interface VariableDraft {
  name: string
  defaultValue: string
  description: string
}

const route = useRoute()
const appId = computed(() => String(route.params.appId || ''))

const app = ref<StudioApp | null>(null)
const name = ref('')
const systemPrompt = ref('')
const kbIds = ref<string[]>([])
const skillIds = ref<string[]>([])
const mcpIds = ref<string[]>([])
const pluginIds = ref<string[]>([])
const variables = ref<VariableDraft[]>([])
const toolMode = ref('MANUAL')

const knowledgeBases = ref<KbView[]>([])
const skills = ref<Skill[]>([])
const mcpServers = ref<McpServer[]>([])
const plugins = ref<Plugin[]>([])
const variableSyntax = '{{变量名}}'

const saving = ref(false)
const error = ref('')
const savedTip = ref('')

const messages = ref<PreviewMessage[]>([])
const draft = ref('')
const streaming = ref(false)

async function load() {
  error.value = ''
  try {
    const [detail, kbs, skillList, servers, pluginList] = await Promise.all([
      studioApi.app(appId.value),
      get<KbView[]>('/knowledge-bases').catch(() => [] as KbView[]),
      studioApi.skills().catch(() => [] as Skill[]),
      studioApi.mcpServers().catch(() => [] as McpServer[]),
      pluginApi.list().catch(() => [] as Plugin[])
    ])
    app.value = detail
    name.value = detail.name
    systemPrompt.value = String(detail.config?.systemPrompt || '')
    kbIds.value = arrayOf(detail.config?.knowledgeBaseIds)
    skillIds.value = arrayOf(detail.config?.skillIds)
    mcpIds.value = arrayOf(detail.config?.mcpServerIds)
    pluginIds.value = arrayOf(detail.config?.pluginIds)
    toolMode.value = String(detail.config?.toolMode || 'MANUAL')
    variables.value = arrayOfVariables(detail.config?.variables)
    knowledgeBases.value = kbs
    skills.value = skillList
    mcpServers.value = servers
    plugins.value = pluginList
  } catch (err) {
    error.value = (err as Error).message
  }
}

function arrayOf(value: unknown): string[] {
  return Array.isArray(value) ? value.map(String) : []
}

function arrayOfVariables(value: unknown): VariableDraft[] {
  if (!Array.isArray(value)) {
    return []
  }
  return value
    .filter((item) => item && typeof item === 'object' && item.name)
    .map((item: Record<string, unknown>) => ({
      name: String(item.name),
      defaultValue: String(item.defaultValue ?? ''),
      description: String(item.description ?? '')
    }))
}

function addVariable() {
  variables.value.push({ name: '', defaultValue: '', description: '' })
}

function toggle(list: string[], id: string) {
  const index = list.indexOf(id)
  if (index >= 0) {
    list.splice(index, 1)
  } else {
    list.push(id)
  }
}

async function save() {
  saving.value = true
  error.value = ''
  savedTip.value = ''
  try {
    const config = {
      ...(app.value?.config || {}),
      systemPrompt: systemPrompt.value,
      knowledgeBaseIds: kbIds.value,
      skillIds: skillIds.value,
      mcpServerIds: mcpIds.value,
      pluginIds: pluginIds.value,
      toolMode: toolMode.value,
      variables: variables.value.filter((item) => item.name.trim())
    }
    const updated = await studioApi.updateApp(appId.value, { name: name.value, config })
    app.value = updated
    savedTip.value = '配置已保存'
    window.setTimeout(() => {
      savedTip.value = ''
    }, 2000)
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    saving.value = false
  }
}

function clearChat() {
  messages.value = []
}

async function send() {
  const text = draft.value.trim()
  if (!text || streaming.value) {
    return
  }
  draft.value = ''
  const history = messages.value.map((message) => ({ role: message.role, content: message.content }))
  messages.value.push({ role: 'user', content: text })
  messages.value.push({ role: 'assistant', content: '', citations: [], steps: [] })
  const target = messages.value[messages.value.length - 1]
  streaming.value = true

  try {
    await streamChat(
      `/api/v1/studio/apps/${appId.value}/completions`,
      { message: text, history },
      getToken(),
      {
        onCitations: (citations) => {
          target.citations = citations as Citation[]
        },
        onStep: (step) => {
          target.steps?.push(step)
        },
        onToolCall: (step) => {
          target.steps?.push(step)
        },
        onToolResult: (step) => {
          const existing = target.steps?.find((item) => item.seq === step.seq)
          if (existing) {
            existing.ok = step.ok
            existing.result = step.result
            existing.latencyMs = step.latencyMs
          } else {
            target.steps?.push(step)
          }
        },
        onDelta: (delta) => {
          target.content += delta
        },
        onError: (message) => {
          error.value = message
        }
      }
    )
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    streaming.value = false
  }
}

watch(
  () => route.params.appId,
  () => load()
)

onMounted(load)
</script>

<style scoped>
.agent-layout {
  display: grid;
  grid-template-columns: minmax(0, 380px) minmax(0, 1fr);
  gap: 18px;
  align-items: start;
}

.check-row {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  padding: 3px 0;
}

.var-row {
  display: grid;
  grid-template-columns: 1fr 1fr 1.2fr auto;
  gap: 6px;
  margin-bottom: 6px;
}

.hint {
  margin: 6px 0 0;
  font-size: 12px;
  color: var(--text-muted);
}

.preview {
  display: flex;
  flex-direction: column;
  min-height: 520px;
}

.preview-head {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 16px;
  border-bottom: 1px solid var(--border);
  font-weight: 600;
  font-size: 13px;
}

.messages {
  flex: 1;
  overflow-y: auto;
  padding: 16px;
  display: flex;
  flex-direction: column;
  gap: 14px;
  max-height: 460px;
}

.msg-role {
  font-size: 11px;
  color: var(--text-muted);
  margin-bottom: 3px;
}

.msg-body {
  white-space: pre-wrap;
  font-size: 14px;
  background: var(--surface-muted);
  border-radius: 8px;
  padding: 10px 12px;
}

.msg.user .msg-body {
  background: var(--primary-soft);
}

.traces {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin-bottom: 6px;
}

.trace {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 11px;
  color: var(--text-muted);
}

.trace-seq {
  width: 16px;
  height: 16px;
  border-radius: 50%;
  background: #eef2f7;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 10px;
}

.trace-name {
  font-weight: 600;
  color: var(--text);
}

.trace-args {
  max-width: 220px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
}

.trace-fail {
  color: #c0392b;
}

.cites {
  margin-top: 6px;
}

.cite {
  font-size: 12px;
  color: var(--text-muted);
  border-left: 2px solid var(--border);
  padding-left: 8px;
  margin-top: 4px;
}

.composer {
  display: flex;
  gap: 10px;
  padding: 12px 16px;
  border-top: 1px solid var(--border);
  align-items: flex-end;
}

@media (max-width: 1200px) {
  .agent-layout {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
