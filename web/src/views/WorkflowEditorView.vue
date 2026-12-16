<template>
  <div class="editor">
    <div class="editor-head">
      <RouterLink to="/workflows" class="btn btn-sm">返回</RouterLink>
      <input v-model="name" class="input name-input" placeholder="工作流名称" />
      <span class="space" />
      <span v-if="dirty" class="muted">未保存</span>
      <div class="zoom">
        <button class="btn btn-sm" @click="fitView">适应</button>
        <button class="btn btn-sm" @click="setScale(scale - 0.1)">-</button>
        <span class="muted">{{ Math.round(scale * 100) }}%</span>
        <button class="btn btn-sm" @click="setScale(scale + 0.1)">+</button>
      </div>
      <button class="btn btn-sm" :disabled="saving" @click="save">
        <span v-if="saving" class="spinner" /><span v-else>保存</span>
      </button>
      <button class="btn btn-sm btn-primary" :disabled="running" @click="run">
        <span v-if="running" class="spinner" /><span v-else>运行</span>
      </button>
    </div>

    <div v-if="error" class="alert alert-error">{{ error }}</div>

    <div class="editor-body">
      <aside class="palette">
        <div v-for="group in NODE_GROUPS" :key="group" class="palette-group">
          <div class="palette-title">{{ group }}</div>
          <button
            v-for="def in defsOf(group)"
            :key="def.type"
            class="palette-item"
            :title="def.desc"
            @click="addNode(def.type)"
          >
            <span class="p-icon" :style="{ background: def.color }">{{ def.icon }}</span>
            <span class="p-label">{{ def.label }}</span>
          </button>
        </div>
      </aside>

      <div
        ref="canvasRef"
        class="canvas"
        @click="onCanvasClick"
        @wheel.prevent="onWheel"
      >
        <div
          class="canvas-inner"
          :style="{
            transform: `scale(${scale})`,
            width: canvasSize.width + 'px',
            height: canvasSize.height + 'px'
          }"
        >
          <svg class="edges" :width="canvasSize.width" :height="canvasSize.height">
            <defs>
              <marker id="arrow" markerWidth="9" markerHeight="9" refX="8" refY="4.5" orient="auto">
                <path d="M0,0 L9,4.5 L0,9 z" fill="var(--canvas-edge)" />
              </marker>
            </defs>
            <path v-for="edge in edgePaths" :key="edge.id" :d="edge.d" class="edge" marker-end="url(#arrow)" />
            <path v-if="connectLine" :d="connectLine" class="edge pending" />
          </svg>

          <div
            v-for="node in nodes"
            :key="node.id"
            class="node"
            :class="{ selected: selectedId === node.id, comment: node.type === 'COMMENT' }"
            :style="{ left: node.x + 'px', top: node.y + 'px', borderTopColor: colorOf(node.type) }"
            @mousedown.stop="startDrag(node, $event)"
            @click.stop="onNodeClick(node)"
          >
            <div class="node-head">
              <span class="node-icon" :style="{ background: colorOf(node.type) }">{{ iconOf(node.type) }}</span>
              <span class="node-name">{{ node.name }}</span>
            </div>
            <div class="node-meta">{{ typeLabel(node.type) }}</div>
            <div class="port port-in" />
            <div class="port port-out" @mousedown.stop="startConnect(node, $event)" />
          </div>
        </div>
        <div v-if="connecting" class="connect-hint">点击目标节点完成连线，点击空白处取消</div>
      </div>

      <aside class="inspector">
        <div v-if="!selected" class="empty">在左侧选择一个节点类型添加到画布，点击节点即可配置。</div>
        <div v-else>
          <div class="inspector-head">
            <span class="node-icon" :style="{ background: colorOf(selected.type) }">{{ iconOf(selected.type) }}</span>
            <div>
              <div class="inspector-title">{{ typeLabel(selected.type) }}</div>
              <div class="muted">{{ defOf(selected.type)?.desc }}</div>
            </div>
            <span class="space" />
            <button class="btn btn-sm btn-danger" @click="removeNode(selected.id)">删除</button>
          </div>

          <div class="field">
            <label>节点名称</label>
            <input v-model="selected.name" class="input" />
          </div>

          <div v-for="field in fieldsOf(selected)" :key="field.key" class="field">
            <label>{{ field.label }}</label>

            <input
              v-if="field.type === 'text'"
              v-model="selected.config[field.key]"
              class="input"
              :placeholder="field.placeholder || ''"
            />
            <textarea
              v-else-if="field.type === 'textarea'"
              v-model="selected.config[field.key]"
              class="textarea"
              :rows="field.rows || 4"
              :placeholder="field.placeholder || ''"
            />
            <input
              v-else-if="field.type === 'number'"
              v-model.number="selected.config[field.key]"
              class="input"
              type="number"
              :placeholder="field.placeholder || ''"
            />
            <select
              v-else-if="field.type === 'select'"
              v-model="selected.config[field.key]"
              class="select"
            >
              <option v-for="option in field.options" :key="option.value" :value="option.value">
                {{ option.label }}
              </option>
            </select>

            <div v-else-if="field.type === 'kb-multi'" class="check-list">
              <div v-if="!knowledgeBases.length" class="muted">还没有知识库，请先到知识库平台创建。</div>
              <label v-for="kb in knowledgeBases" :key="kb.id" class="check-row">
                <input
                  type="checkbox"
                  :checked="(selected.config.kbIds || []).includes(kb.id)"
                  @change="toggleInArray(selected.config, 'kbIds', kb.id)"
                />
                {{ kb.name }}
              </label>
            </div>

            <div v-else-if="field.type === 'mcp-server-multi'" class="check-list">
              <div v-if="!mcpServers.length" class="muted">还没有 MCP 服务器，请先到 MCP Hub 注册。</div>
              <label v-for="server in mcpServers" :key="server.id" class="check-row">
                <input
                  type="checkbox"
                  :checked="(selected.config[field.key] || []).includes(server.id)"
                  @change="toggleInArray(selected.config, field.key, server.id)"
                />
                {{ server.name }}
              </label>
            </div>

            <div v-else-if="field.type === 'skill-multi'" class="check-list">
              <div v-if="!skills.length" class="muted">暂无可选技能。</div>
              <label v-for="skill in skills" :key="skill.id" class="check-row">
                <input
                  type="checkbox"
                  :checked="(selected.config[field.key] || []).includes(skill.id)"
                  @change="toggleInArray(selected.config, field.key, skill.id)"
                />
                {{ skill.name }}
              </label>
            </div>

            <select v-else-if="field.type === 'mcp-server'" v-model="selected.config[field.key]" class="select">
              <option value="">请选择 MCP 服务器</option>
              <option v-for="server in mcpServers" :key="server.id" :value="server.id">{{ server.name }}</option>
            </select>
            <select v-else-if="field.type === 'mcp-tool'" v-model="selected.config[field.key]" class="select">
              <option value="">请选择工具</option>
              <option
                v-for="tool in toolsOf(selected.config[field.dependsOn || 'serverId'])"
                :key="tool.name"
                :value="tool.name"
              >
                {{ tool.name }}
              </option>
            </select>
            <select v-else-if="field.type === 'plugin'" v-model="selected.config[field.key]" class="select">
              <option value="">请选择插件</option>
              <option v-for="plugin in plugins" :key="plugin.id" :value="plugin.id">{{ plugin.name }}</option>
            </select>
            <select v-else-if="field.type === 'workflow-app'" v-model="selected.config[field.key]" class="select">
              <option value="">请选择工作流</option>
              <option v-for="item in workflowApps" :key="item.id" :value="item.id">{{ item.name }}</option>
            </select>

            <textarea
              v-else-if="field.type === 'json'"
              v-model="selected.config[field.key]"
              class="textarea mono"
              :rows="field.rows || 4"
              :placeholder="field.placeholder || '{}'"
            />

            <div v-else-if="field.type === 'list'" class="list-field">
              <div v-for="(row, index) in listOf(selected, field)" :key="index" class="list-row">
                <div
                  v-for="sub in field.fields"
                  :key="sub.key"
                  class="list-cell"
                  :style="{ flexBasis: (sub.width || 120) + 'px' }"
                >
                  <select v-if="sub.type === 'select'" v-model="row[sub.key]" class="select">
                    <option v-for="option in sub.options" :key="option.value" :value="option.value">
                      {{ option.label }}
                    </option>
                  </select>
                  <textarea
                    v-else-if="sub.type === 'textarea'"
                    v-model="row[sub.key]"
                    class="textarea"
                    rows="2"
                    :placeholder="sub.placeholder || ''"
                  />
                  <input v-else v-model="row[sub.key]" class="input" :placeholder="sub.placeholder || ''" />
                </div>
                <button class="btn btn-sm btn-danger" @click="removeRow(selected, field, index)">删</button>
              </div>
              <button class="btn btn-sm" @click="addRow(selected, field)">+ 添加一项</button>
            </div>

            <div v-if="field.help" class="field-help">{{ field.help }}</div>
          </div>

          <div v-if="outgoing(selected.id).length" class="field">
            <label>出边</label>
            <div v-for="edge in outgoing(selected.id)" :key="edge.id" class="edge-row">
              <span class="mono">→ {{ targetName(edge.target) }}</span>
              <select
                v-if="branchOptions(selected).length"
                v-model="edge.sourceHandle"
                class="select"
                style="max-width: 132px"
              >
                <option :value="null">默认</option>
                <option v-for="option in branchOptions(selected)" :key="option.value" :value="option.value">
                  {{ option.label }}
                </option>
              </select>
              <button class="btn btn-sm btn-danger" @click="removeEdge(edge.id)">删除</button>
            </div>
          </div>
        </div>
      </aside>
    </div>

    <div class="run-panel card">
      <div class="run-head">
        <input v-model="runInput" class="input" placeholder="运行输入，例如：我要申请退款" />
        <button class="btn btn-primary" :disabled="running" @click="run">运行</button>
        <div class="tabs run-tabs">
          <button class="tab" :class="{ active: tab === 'output' }" @click="tab = 'output'">输出</button>
          <button class="tab" :class="{ active: tab === 'steps' }" @click="tab = 'steps'">步骤</button>
          <button class="tab" :class="{ active: tab === 'history' }" @click="showHistory">历史</button>
          <button class="tab" :class="{ active: tab === 'triggers' }" @click="showTriggers">触发器</button>
        </div>
      </div>

      <div v-if="tab === 'output'" class="run-body">
        <div v-if="!runResult" class="muted">还没有运行结果。填好输入后点击「运行」。</div>
        <template v-else>
          <div class="row">
            <span class="tag" :class="runResult.status === 'SUCCESS' ? 'tag-ready' : 'tag-failed'">
              {{ runResult.status }}
            </span>
            <span class="muted">耗时 {{ runResult.durationMs }} ms · {{ runResult.steps.length }} 个节点</span>
          </div>
          <div v-if="runResult.error" class="alert alert-error mt-16">{{ runResult.error }}</div>
          <pre class="code-block mt-16">{{ runResult.output || '（无输出）' }}</pre>
        </template>
      </div>

      <div v-if="tab === 'steps'" class="run-body">
        <div v-if="!runResult?.steps.length" class="muted">还没有运行结果。</div>
        <table v-else>
          <thead>
            <tr>
              <th style="width: 150px">节点</th>
              <th style="width: 110px">类型</th>
              <th style="width: 80px">耗时</th>
              <th>输出</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="(step, index) in runResult.steps" :key="index">
              <td>{{ step.nodeName }}</td>
              <td><span class="tag">{{ typeLabel(step.type) }}</span></td>
              <td class="muted">{{ step.durationMs }} ms</td>
              <td class="mono">{{ truncate(step.output, 160) }}</td>
              <td style="width: 110px">
                <button class="btn btn-sm" :disabled="running" @click="replayFrom(step.nodeId)">从此步重跑</button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <div v-if="tab === 'history'" class="run-body">
        <div v-if="!history.length" class="muted">暂无运行记录。</div>
        <table v-else>
          <thead>
            <tr>
              <th style="width: 170px">时间</th>
              <th style="width: 90px">状态</th>
              <th style="width: 80px">耗时</th>
              <th>输入</th>
              <th>输出</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in history" :key="item.id">
              <td class="muted">{{ formatTime(item.startedAt) }}</td>
              <td>
                <span class="tag" :class="item.status === 'SUCCESS' ? 'tag-ready' : 'tag-failed'">
                  {{ item.status }}
                </span>
              </td>
              <td class="muted">{{ item.durationMs }} ms</td>
              <td class="mono">{{ truncate(item.input, 40) }}</td>
              <td class="mono">{{ truncate(item.output, 60) }}</td>
              <td style="width: 90px">
                <button class="btn btn-sm" :disabled="running" @click="replayRun(item.id)">重跑</button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <div v-if="tab === 'triggers'" class="run-body">
        <div class="row row-wrap">
          <select v-model="triggerForm.type" class="select" style="max-width: 140px">
            <option value="WEBHOOK">Webhook</option>
            <option value="CRON">定时任务</option>
          </select>
          <input
            v-if="triggerForm.type === 'CRON'"
            v-model="triggerForm.cron"
            class="input"
            placeholder="0 9 * * *"
            style="max-width: 160px"
          />
          <input v-model="triggerForm.input" class="input" placeholder="默认输入（可选）" style="max-width: 260px" />
          <button class="btn btn-primary" :disabled="busyTrigger" @click="createTrigger">创建触发器</button>
        </div>

        <div v-if="!triggers.length" class="muted mt-16">
          还没有触发器。Webhook 会生成公开调用地址；定时任务按 cron 自动运行。
        </div>
        <table v-else class="mt-16">
          <thead>
            <tr>
              <th style="width: 80px">类型</th>
              <th>地址 / 表达式</th>
              <th style="width: 160px">上次运行</th>
              <th style="width: 80px">状态</th>
              <th style="width: 150px">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in triggers" :key="item.id">
              <td><span class="tag">{{ item.type === 'CRON' ? '定时' : 'Webhook' }}</span></td>
              <td>
                <div v-if="item.type === 'WEBHOOK'" class="row">
                  <span class="mono hook">{{ hookUrl(item) }}</span>
                  <button class="btn btn-sm" @click="copyHook(item)">复制</button>
                </div>
                <span v-else class="mono">{{ item.cron }}</span>
              </td>
              <td class="muted">{{ item.lastRunAt ? formatTime(item.lastRunAt) : '-' }}</td>
              <td>
                <span class="tag" :class="item.enabled ? 'tag-ready' : 'tag-failed'">
                  {{ item.enabled ? '启用' : '停用' }}
                </span>
              </td>
              <td>
                <div class="row">
                  <button class="btn btn-sm" @click="toggleTrigger(item)">{{ item.enabled ? '停用' : '启用' }}</button>
                  <button class="btn btn-sm btn-danger" @click="deleteTrigger(item)">删除</button>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import { get } from '@/api/client'
import { appApi, pluginApi } from '@/api/apps'
import { studioApi } from '@/api/studio'
import type {
  KbView,
  McpServer,
  McpTool,
  Plugin,
  Skill,
  StudioApp,
  WorkflowEdge,
  WorkflowNode,
  WorkflowRun,
  WorkflowTrigger
} from '@/api/types'
import {
  NODE_DEFS,
  NODE_GROUPS,
  branchOptions,
  colorOf,
  createNode,
  iconOf,
  nodeDef,
  typeLabel
} from '@/workflow/nodeRegistry'
import type { NodeDef, NodeField } from '@/workflow/nodeRegistry'

const NODE_W = 190
const NODE_H = 76

const route = useRoute()
const appId = computed(() => String(route.params.appId || ''))

const app = ref<StudioApp | null>(null)
const name = ref('')
const nodes = ref<WorkflowNode[]>([])
const edges = ref<WorkflowEdge[]>([])
const selectedId = ref('')
const knowledgeBases = ref<KbView[]>([])
const mcpServers = ref<McpServer[]>([])
const plugins = ref<Plugin[]>([])
const workflowApps = ref<StudioApp[]>([])
const triggers = ref<WorkflowTrigger[]>([])
const triggerForm = reactive({ type: 'WEBHOOK', cron: '0 9 * * *', input: '' })
const skills = ref<Skill[]>([])

const canvasRef = ref<HTMLElement | null>(null)
const error = ref('')
const saving = ref(false)
const running = ref(false)
const dirty = ref(false)
const busyTrigger = ref(false)
const loaded = ref(false)
const scale = ref(1)

const connecting = ref<{ sourceId: string } | null>(null)
const cursor = ref({ x: 0, y: 0 })

const runInput = ref('')
const runResult = ref<WorkflowRun | null>(null)
const history = ref<WorkflowRun[]>([])
const tab = ref('output')

let dragState: { nodeId: string; offsetX: number; offsetY: number } | null = null

const selected = computed(() => nodes.value.find((node) => node.id === selectedId.value) || null)
const nodeMap = computed(() => new Map(nodes.value.map((node) => [node.id, node])))

/** 画布随节点范围增长，避免固定大尺寸带来的空白与定位偏差。 */
const canvasSize = computed(() => {
  let maxX = 0
  let maxY = 0
  for (const node of nodes.value) {
    maxX = Math.max(maxX, node.x)
    maxY = Math.max(maxY, node.y)
  }
  return {
    width: Math.max(1200, maxX + NODE_W + 280),
    height: Math.max(680, maxY + NODE_H + 240)
  }
})

const edgePaths = computed(() =>
  edges.value
    .map((edge) => {
      const source = nodeMap.value.get(edge.source)
      const target = nodeMap.value.get(edge.target)
      if (!source || !target) {
        return { id: edge.id, d: '' }
      }
      return {
        id: edge.id,
        d: curve(source.x + NODE_W, source.y + NODE_H / 2, target.x, target.y + NODE_H / 2)
      }
    })
    .filter((item) => item.d)
)

const connectLine = computed(() => {
  if (!connecting.value) {
    return ''
  }
  const source = nodeMap.value.get(connecting.value.sourceId)
  if (!source) {
    return ''
  }
  return curve(source.x + NODE_W, source.y + NODE_H / 2, cursor.value.x, cursor.value.y)
})

function curve(x1: number, y1: number, x2: number, y2: number) {
  const dx = Math.max(60, Math.abs(x2 - x1) / 2)
  return `M${x1},${y1} C${x1 + dx},${y1} ${x2 - dx},${y2} ${x2},${y2}`
}

function defsOf(group: string): NodeDef[] {
  return NODE_DEFS.filter((item) => item.group === group)
}

function defOf(type: string) {
  return nodeDef(type)
}

function fieldsOf(node: WorkflowNode): NodeField[] {
  return defOf(node.type)?.fields || []
}

async function load() {
  error.value = ''
  loaded.value = false
  try {
    const [detail, kbs, servers, pluginList, workflowList, skillList] = await Promise.all([
      studioApi.app(appId.value),
      get<KbView[]>('/knowledge-bases').catch(() => [] as KbView[]),
      studioApi.mcpServers().catch(() => [] as McpServer[]),
      pluginApi.list().catch(() => [] as Plugin[]),
      studioApi.apps('WORKFLOW').catch(() => [] as StudioApp[]),
      studioApi.skills().catch(() => [] as Skill[])
    ])
    app.value = detail
    name.value = detail.name
    const graph = detail.config?.graph || {}
    nodes.value = Array.isArray(graph.nodes) ? JSON.parse(JSON.stringify(graph.nodes)) : []
    edges.value = Array.isArray(graph.edges) ? JSON.parse(JSON.stringify(graph.edges)) : []
    knowledgeBases.value = kbs
    mcpServers.value = servers
    plugins.value = pluginList
    workflowApps.value = workflowList.filter((item) => item.id !== appId.value)
    skills.value = skillList
    selectedId.value = nodes.value.length ? nodes.value[0].id : ''
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    loaded.value = true
    dirty.value = false
  }
}

watch(
  () => route.params.appId,
  () => load()
)

watch(
  [nodes, edges, name],
  () => {
    if (loaded.value) {
      dirty.value = true
    }
  },
  { deep: true }
)

function addNode(type: string) {
  const node = createNode(type, nodes.value.length)
  nodes.value.push(node as WorkflowNode)
  selectedId.value = node.id
}

function removeNode(nodeId: string) {
  nodes.value = nodes.value.filter((node) => node.id !== nodeId)
  edges.value = edges.value.filter((edge) => edge.source !== nodeId && edge.target !== nodeId)
  if (selectedId.value === nodeId) {
    selectedId.value = ''
  }
}

function removeEdge(edgeId: string) {
  edges.value = edges.value.filter((edge) => edge.id !== edgeId)
}

function outgoing(nodeId: string) {
  return edges.value.filter((edge) => edge.source === nodeId)
}

function targetName(nodeId: string) {
  return nodeMap.value.get(nodeId)?.name || nodeId
}

function toggleInArray(config: Record<string, any>, key: string, value: string) {
  const current: string[] = Array.isArray(config[key]) ? config[key] : []
  config[key] = current.includes(value)
    ? current.filter((item) => item !== value)
    : [...current, value]
}

function toolsOf(serverId: string): McpTool[] {
  return mcpServers.value.find((server) => server.id === serverId)?.tools || []
}

function listOf(node: WorkflowNode, field: NodeField): Record<string, string>[] {
  const value = node.config[field.key]
  return Array.isArray(value) ? (value as Record<string, string>[]) : []
}

function addRow(node: WorkflowNode, field: NodeField) {
  // 首次编辑时才创建数组，避免渲染期间修改数据触发重复更新
  if (!Array.isArray(node.config[field.key])) {
    node.config[field.key] = []
  }
  node.config[field.key].push({ ...(field.blank || {}) })
}

function removeRow(node: WorkflowNode, field: NodeField, index: number) {
  const rows = listOf(node, field)
  rows.splice(index, 1)
}

function setScale(value: number) {
  scale.value = Math.min(1.6, Math.max(0.4, Math.round(value * 10) / 10))
}

/** 按节点包围盒自动缩放，一屏看全流程。 */
function fitView() {
  const container = canvasRef.value
  if (!container || !nodes.value.length) {
    setScale(1)
    return
  }
  let maxX = 0
  let maxY = 0
  for (const node of nodes.value) {
    maxX = Math.max(maxX, node.x + NODE_W)
    maxY = Math.max(maxY, node.y + NODE_H)
  }
  const padding = 90
  const scaleX = (container.clientWidth - padding) / Math.max(1, maxX)
  const scaleY = (container.clientHeight - padding) / Math.max(1, maxY)
  setScale(Math.min(1, Math.max(0.4, Math.min(scaleX, scaleY))))
}

function onWheel(event: WheelEvent) {
  setScale(scale.value + (event.deltaY > 0 ? -0.1 : 0.1))
}

function canvasPoint(event: MouseEvent) {
  const rect = canvasRef.value?.getBoundingClientRect()
  if (!rect) {
    return { x: 0, y: 0 }
  }
  return {
    x: (event.clientX - rect.left) / scale.value,
    y: (event.clientY - rect.top) / scale.value
  }
}

function startDrag(node: WorkflowNode, event: MouseEvent) {
  selectedId.value = node.id
  if (connecting.value) {
    return
  }
  const point = canvasPoint(event)
  dragState = { nodeId: node.id, offsetX: point.x - node.x, offsetY: point.y - node.y }
}

function startConnect(node: WorkflowNode, event: MouseEvent) {
  event.stopPropagation()
  selectedId.value = node.id
  connecting.value = { sourceId: node.id }
  cursor.value = canvasPoint(event)
}

function onMouseMove(event: MouseEvent) {
  if (dragState) {
    const point = canvasPoint(event)
    const node = nodes.value.find((item) => item.id === dragState?.nodeId)
    if (node) {
      // 吸附到 8px 网格，连线更容易对齐
      node.x = Math.max(0, Math.round((point.x - dragState.offsetX) / 8) * 8)
      node.y = Math.max(0, Math.round((point.y - dragState.offsetY) / 8) * 8)
    }
  }
  if (connecting.value) {
    cursor.value = canvasPoint(event)
  }
}

function onMouseUp() {
  dragState = null
}

function onNodeClick(node: WorkflowNode) {
  if (connecting.value) {
    if (connecting.value.sourceId !== node.id
      && !edges.value.some((edge) => edge.source === connecting.value?.sourceId && edge.target === node.id)) {
      edges.value.push({
        id: `e-${Date.now().toString(36)}`,
        source: connecting.value.sourceId,
        target: node.id,
        sourceHandle: null
      })
    }
    connecting.value = null
    return
  }
  selectedId.value = node.id
}

function onCanvasClick() {
  connecting.value = null
  selectedId.value = ''
}

async function save() {
  saving.value = true
  error.value = ''
  try {
    const config = {
      ...(app.value?.config || {}),
      graph: { nodes: nodes.value, edges: edges.value }
    }
    const updated = await studioApi.updateApp(appId.value, { name: name.value, config })
    app.value = updated
    dirty.value = false
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    saving.value = false
  }
}

async function run() {
  running.value = true
  error.value = ''
  try {
    if (dirty.value) {
      await save()
    }
    runResult.value = await studioApi.runWorkflow(appId.value, runInput.value)
    tab.value = 'output'
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    running.value = false
  }
}

async function showHistory() {
  tab.value = 'history'
  try {
    history.value = await studioApi.runs(appId.value)
  } catch (err) {
    error.value = (err as Error).message
  }
}

async function replayRun(runId: string) {
  running.value = true
  error.value = ''
  try {
    runResult.value = await appApi.replayRun(appId.value, runId)
    tab.value = 'output'
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    running.value = false
  }
}

async function replayFrom(nodeId: string) {
  if (!runResult.value) {
    return
  }
  running.value = true
  error.value = ''
  try {
    runResult.value = await appApi.replayRun(appId.value, runResult.value.id, nodeId)
    tab.value = 'output'
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    running.value = false
  }
}

async function showTriggers() {
  tab.value = 'triggers'
  try {
    triggers.value = await appApi.triggers(appId.value)
  } catch (err) {
    error.value = (err as Error).message
  }
}

async function createTrigger() {
  busyTrigger.value = true
  error.value = ''
  try {
    if (dirty.value) {
      await save()
    }
    await appApi.createTrigger(appId.value, {
      type: triggerForm.type,
      cron: triggerForm.type === 'CRON' ? triggerForm.cron : undefined,
      input: triggerForm.input || undefined
    })
    triggerForm.input = ''
    await showTriggers()
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    busyTrigger.value = false
  }
}

async function toggleTrigger(item: WorkflowTrigger) {
  try {
    await appApi.toggleTrigger(item.id, !item.enabled)
    await showTriggers()
  } catch (err) {
    error.value = (err as Error).message
  }
}

async function deleteTrigger(item: WorkflowTrigger) {
  if (!window.confirm('删除该触发器？')) {
    return
  }
  try {
    await appApi.deleteTrigger(item.id)
    await showTriggers()
  } catch (err) {
    error.value = (err as Error).message
  }
}

function hookUrl(item: WorkflowTrigger) {
  if (typeof window === 'undefined') {
    return item.hookPath || ''
  }
  return `${window.location.origin}${item.hookPath || ''}`
}

async function copyHook(item: WorkflowTrigger) {
  try {
    await navigator.clipboard.writeText(hookUrl(item))
  } catch {
    error.value = '复制失败，请手动选择地址'
  }
}

function truncate(value: string, max: number) {
  if (!value) return ''
  return value.length <= max ? value : value.slice(0, max) + '...'
}

function formatTime(value: string) {
  return value ? new Date(value).toLocaleString('zh-CN', { hour12: false }) : '-'
}

onMounted(async () => {
  document.addEventListener('mousemove', onMouseMove)
  document.addEventListener('mouseup', onMouseUp)
  await load()
})

onBeforeUnmount(() => {
  document.removeEventListener('mousemove', onMouseMove)
  document.removeEventListener('mouseup', onMouseUp)
})
</script>

<style scoped>
.editor {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.editor-head {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.name-input {
  max-width: 300px;
  font-weight: 600;
}

.zoom {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 0 4px;
}

.editor-body {
  display: grid;
  grid-template-columns: 176px minmax(0, 1fr) 336px;
  gap: 14px;
  height: clamp(460px, calc(100vh - 340px), 760px);
}

.palette {
  background: var(--surface);
  border: 1px solid var(--border);
  border-radius: var(--radius);
  padding: 10px;
  overflow-y: auto;
}

.palette-group + .palette-group {
  margin-top: 12px;
}

.palette-title {
  font-size: 11px;
  letter-spacing: 0.08em;
  color: var(--text-muted);
  padding: 0 4px 6px;
}

.palette-item {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  padding: 6px 6px;
  border: 1px solid transparent;
  border-radius: 8px;
  background: transparent;
  text-align: left;
  font-size: 13px;
}

.palette-item:hover {
  background: var(--surface-muted);
  border-color: var(--border);
}

.p-icon {
  width: 22px;
  height: 22px;
  border-radius: 6px;
  color: var(--primary-on);
  font-size: 11px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.p-label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.canvas {
  position: relative;
  overflow: hidden;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background:
    radial-gradient(circle, var(--canvas-dot) 1px, transparent 1px) 0 0 / 20px 20px,
    var(--canvas-bg);
  cursor: default;
}

.canvas-inner {
  position: absolute;
  top: 0;
  left: 0;
  transform-origin: 0 0;
}

.edges {
  position: absolute;
  top: 0;
  left: 0;
  pointer-events: none;
}

.edge {
  fill: none;
  stroke: var(--canvas-edge);
  stroke-width: 1.8;
}

.edge.pending {
  stroke: var(--primary);
  stroke-dasharray: 6 4;
}

.node {
  position: absolute;
  width: 190px;
  min-height: 76px;
  background: var(--surface);
  border: 1px solid var(--border);
  border-top: 3px solid var(--primary);
  border-radius: 10px;
  box-shadow: var(--shadow);
  cursor: grab;
  user-select: none;
  padding: 8px 10px 10px;
}

.node.selected {
  border-color: var(--primary);
  box-shadow: 0 0 0 3px var(--primary-ring), var(--shadow);
}

.node.comment {
  background: var(--canvas-note);
  border-style: dashed;
}

.node-head {
  display: flex;
  align-items: center;
  gap: 8px;
}

.node-icon {
  width: 24px;
  height: 24px;
  border-radius: 6px;
  color: var(--primary-on);
  font-size: 11px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.node-name {
  font-size: 13px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.node-meta {
  margin-top: 6px;
  font-size: 11px;
  color: var(--text-muted);
}

.port {
  position: absolute;
  top: 50%;
  width: 12px;
  height: 12px;
  border-radius: 50%;
  background: var(--surface);
  border: 2px solid var(--canvas-edge);
  transform: translateY(-50%);
}

.port-in {
  left: -7px;
}

.port-out {
  right: -7px;
  cursor: crosshair;
}

.port-out:hover {
  border-color: var(--primary);
  background: var(--primary);
}

.connect-hint {
  position: absolute;
  left: 50%;
  bottom: 12px;
  transform: translateX(-50%);
  background: var(--info-soft);
  color: var(--info-text);
  border: 1px solid var(--info-border);
  border-radius: 999px;
  padding: 4px 14px;
  font-size: 12px;
}

.inspector {
  background: var(--surface);
  border: 1px solid var(--border);
  border-radius: var(--radius);
  padding: 14px;
  overflow-y: auto;
}

.inspector-head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 14px;
}

.inspector-title {
  font-size: 14px;
  font-weight: 600;
}

.field-help {
  margin-top: 4px;
  font-size: 11px;
  color: var(--text-muted);
  line-height: 1.5;
}

.check-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.check-row {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}

.list-field {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.list-row {
  display: flex;
  align-items: flex-start;
  flex-wrap: wrap;
  gap: 6px;
  padding: 8px;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: var(--surface-muted);
}

.list-cell {
  flex: 1 1 120px;
  min-width: 0;
}

.list-cell > * {
  width: 100%;
}

.edge-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 6px;
}

.run-panel {
  padding: 12px 14px;
}

.run-head {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.run-head .input {
  max-width: 380px;
}

.run-tabs {
  border-bottom: none;
  margin-bottom: 0;
  margin-left: auto;
}

.run-body {
  margin-top: 10px;
  max-height: 280px;
  overflow: auto;
}

@media (max-width: 1400px) {
  .editor-body {
    grid-template-columns: 160px minmax(0, 1fr) 310px;
  }
}

@media (max-width: 1080px) {
  .editor-body {
    grid-template-columns: 150px minmax(0, 1fr);
    height: auto;
  }

  .inspector {
    grid-column: 1 / -1;
    max-height: 420px;
  }

  .canvas {
    min-height: 420px;
  }
}

.hook {
  max-width: 240px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
