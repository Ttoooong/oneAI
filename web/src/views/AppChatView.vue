<template>
  <div class="app-chat">
    <section class="conversation">
      <div class="row chat-head">
        <RouterLink to="/apps" class="btn btn-sm">返回门户</RouterLink>
        <div class="head-text">
          <div class="head-name">{{ app?.name || '应用' }}</div>
          <div class="muted small">{{ app?.description || '直接与应用对话' }}</div>
        </div>
        <span class="space" />
        <span v-if="appType" class="tag" :class="typeClass">{{ typeLabel }}</span>
        <button class="btn btn-sm" :disabled="loadingLogs" @click="toggleHistory">
          {{ showHistory ? '收起历史' : '历史记录' }}
        </button>
      </div>

      <div v-if="error" class="alert alert-error">{{ error }}</div>

      <div ref="messageBox" class="messages">
        <div v-if="!messages.length" class="welcome">
          <h2>{{ app?.name || '应用' }}</h2>
          <p v-if="isWorkflow">描述你的需求，应用会按既定流程处理并给出结果。</p>
          <p v-else>输入问题开始对话。答案会带上引用来源，可点赞或点踩用于后续优化。</p>
        </div>

        <div v-for="msg in messages" :key="msg.id" :class="['msg', msg.role]">
          <div class="msg-role">{{ msg.role === 'user' ? '我' : 'oneAI' }}</div>
          <div class="msg-body">{{ msg.content }}<span v-if="msg.streaming" class="caret"></span></div>

          <div v-if="msg.citations && msg.citations.length" class="citations">
            <div class="citations-title">引用来源</div>
            <div v-for="(cite, index) in msg.citations" :key="cite.chunkId" class="citation">
              <span class="cite-index">[{{ index + 1 }}]</span>
              <span class="cite-doc">{{ cite.documentName }}</span>
              <span v-if="cite.pageNo" class="tag">第 {{ cite.pageNo }} 页</span>
              <span class="cite-score">相似度 {{ cite.score.toFixed(3) }}</span>
              <p class="cite-snippet">{{ cite.snippet }}</p>
            </div>
          </div>

          <div v-if="msg.role === 'assistant' && msg.logId" class="feedback">
            <button
              :class="['fb-btn', { active: msg.feedback === 'GOOD' }]"
              title="回答有帮助"
              @click="sendFeedback(msg, 'GOOD')"
            >
              有帮助
            </button>
            <button
              :class="['fb-btn', { active: msg.feedback === 'BAD' }]"
              title="回答有问题"
              @click="sendFeedback(msg, 'BAD')"
            >
              需改进
            </button>
          </div>
        </div>
      </div>

      <div v-if="variables.length && !isWorkflow" class="variables">
        <div v-for="item in variables" :key="item.name" class="variable">
          <label :for="`var-${item.name}`">{{ item.label }}</label>
          <input
            :id="`var-${item.name}`"
            v-model="variableValues[item.name]"
            class="input"
            :placeholder="item.name"
          />
        </div>
      </div>

      <div class="composer">
        <div v-if="files.length" class="file-row">
          <span v-for="file in files" :key="file.fileId" class="file-chip">
            {{ file.filename }}
            <button class="file-remove" @click="removeFile(file.fileId)">×</button>
          </span>
        </div>
        <div class="input-row">
          <textarea
            v-model="input"
            class="textarea chat-input"
            rows="2"
            placeholder="输入你的问题，Ctrl+Enter 发送"
            @keydown.ctrl.enter="send"
          ></textarea>
          <div class="send-col">
            <button v-if="!isWorkflow" class="btn" :disabled="uploading || sending" @click="pickFile">
              {{ uploading ? '上传中' : '附件' }}
            </button>
            <button class="btn btn-primary" :disabled="!input.trim() || sending" @click="send">
              <span v-if="sending" class="spinner"></span>
              {{ sending ? '生成中' : '发送' }}
            </button>
          </div>
          <input v-if="!isWorkflow" ref="fileInput" type="file" class="hidden-input" @change="onFilePicked" />
        </div>
      </div>
    </section>

    <aside v-if="showHistory" class="history card">
      <div class="history-head">
        <strong>最近对话</strong>
        <button class="btn btn-sm" :disabled="loadingLogs" @click="loadLogs">刷新</button>
      </div>
      <div v-if="!logs.length" class="empty">暂无记录</div>
      <div v-for="log in logs" :key="log.id" class="log-item">
        <div class="log-q">{{ log.question }}</div>
        <div class="log-a">{{ log.answer }}</div>
        <div class="row log-foot">
          <span class="tag">{{ formatTime(log.createdAt) }}</span>
          <span v-if="log.feedback" class="tag tag-ready">{{ log.feedback === 'GOOD' ? '有帮助' : '需改进' }}</span>
        </div>
      </div>
    </aside>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ApiRequestError, getToken, uploadFile } from '@/api/client'
import type { UploadedFile } from '@/api/client'
import { appApi } from '@/api/apps'
import { streamChat } from '@/api/sse'
import type { ChatLog, Citation, StudioApp } from '@/api/types'

interface LocalMessage {
  id: string
  role: 'user' | 'assistant'
  content: string
  citations?: Citation[]
  logId?: string
  feedback?: string | null
  streaming?: boolean
}

interface VariableItem {
  name: string
  label: string
}

const route = useRoute()
const appId = computed(() => String(route.params.appId || ''))

const app = ref<StudioApp | null>(null)
const messages = ref<LocalMessage[]>([])
const input = ref('')
const sending = ref(false)
const error = ref('')
const messageBox = ref<HTMLElement | null>(null)
const fileInput = ref<HTMLInputElement | null>(null)
const files = ref<UploadedFile[]>([])
const uploading = ref(false)
const showHistory = ref(false)
const logs = ref<ChatLog[]>([])
const loadingLogs = ref(false)
const variableValues = ref<Record<string, string>>({})

const variables = computed<VariableItem[]>(() => {
  const raw = app.value?.config?.variables
  if (Array.isArray(raw)) {
    return raw
      .filter((item) => item && typeof item === 'object' && item.name)
      .map((item: Record<string, unknown>) => ({
        name: String(item.name),
        label: String(item.description || item.label || item.name)
      }))
  }
  if (raw && typeof raw === 'object') {
    return Object.keys(raw as Record<string, unknown>).map((name) => ({ name, label: name }))
  }
  return []
})

onMounted(async () => {
  await loadApp()
  const opening = app.value?.config?.openingMessage
  if (typeof opening === 'string' && opening.trim()) {
    messages.value.push({ id: uid(), role: 'assistant', content: opening.trim() })
  } else if (isWorkflow.value) {
    messages.value.push({
      id: uid(),
      role: 'assistant',
      content: '描述你的需求，我会按既定流程处理。'
    })
  }
})

const appType = computed(() => app.value?.type || '')
const isWorkflow = computed(() => appType.value === 'WORKFLOW')
const typeLabel = computed(() => {
  if (isWorkflow.value) {
    return '工作流'
  }
  if (appType.value === 'AGENT') {
    return 'Agent'
  }
  return '对话'
})
const typeClass = computed(() => {
  if (isWorkflow.value) {
    return 'tag-flow'
  }
  if (appType.value === 'AGENT') {
    return 'tag-agent'
  }
  return ''
})

watch(messages, () => scrollToBottom(), { deep: true })

async function loadApp() {
  try {
    app.value = await appApi.get(appId.value)
    const raw = app.value.config?.variables
    const values: Record<string, string> = {}
    if (Array.isArray(raw)) {
      raw.forEach((item: Record<string, unknown>) => {
        if (item?.name) {
          values[String(item.name)] = String(item.defaultValue ?? '')
        }
      })
    } else if (raw && typeof raw === 'object') {
      Object.entries(raw as Record<string, unknown>).forEach(([key, value]) => {
        values[key] = String(value ?? '')
      })
    }
    variableValues.value = values
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '加载应用失败'
  }
}

async function send() {
  const text = input.value.trim()
  if (!text || sending.value) {
    return
  }
  error.value = ''
  messages.value.push({ id: uid(), role: 'user', content: text })
  input.value = ''

  const history = messages.value
    .slice(0, -1)
    .slice(-10)
    .map((msg) => ({ role: msg.role, content: msg.content }))

  const assistant: LocalMessage = { id: uid(), role: 'assistant', content: '', streaming: true }
  messages.value.push(assistant)
  sending.value = true

  await streamChat(
    `/api/v1/studio/apps/${appId.value}/completions`,
    {
      message: text,
      history,
      variables: variableValues.value,
      fileIds: files.value.map((file) => file.fileId)
    },
    getToken(),
    {
      onCitations(list) {
        assistant.citations = list as Citation[]
      },
      onDelta(delta) {
        assistant.content += delta
      },
      onDone(data) {
        assistant.streaming = false
        if (data && typeof data.logId === 'string') {
          assistant.logId = data.logId
        }
        sending.value = false
        files.value = []
        if (showHistory.value) {
          loadLogs()
        }
      },
      onError(message) {
        assistant.streaming = false
        assistant.content = assistant.content || '（生成失败）'
        error.value = message
        sending.value = false
      }
    }
  )
}

async function sendFeedback(msg: LocalMessage, feedback: 'GOOD' | 'BAD') {
  if (!msg.logId) {
    return
  }
  const next = msg.feedback === feedback ? 'NONE' : feedback
  try {
    const updated = await appApi.feedback(msg.logId, next)
    msg.feedback = updated.feedback
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '提交反馈失败'
  }
}

function pickFile() {
  fileInput.value?.click()
}

async function onFilePicked(event: Event) {
  const target = event.target as HTMLInputElement
  const file = target.files?.[0]
  if (!file) {
    return
  }
  uploading.value = true
  error.value = ''
  try {
    files.value.push(await uploadFile(file))
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '文件上传失败'
  } finally {
    uploading.value = false
    target.value = ''
  }
}

function removeFile(fileId: string) {
  files.value = files.value.filter((file) => file.fileId !== fileId)
}

async function toggleHistory() {
  showHistory.value = !showHistory.value
  if (showHistory.value) {
    await loadLogs()
  }
}

async function loadLogs() {
  loadingLogs.value = true
  try {
    logs.value = await appApi.logs(appId.value)
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '加载历史失败'
  } finally {
    loadingLogs.value = false
  }
}

function scrollToBottom() {
  nextTick(() => {
    if (messageBox.value) {
      messageBox.value.scrollTop = messageBox.value.scrollHeight
    }
  })
}

function uid() {
  return Math.random().toString(36).slice(2) + Date.now().toString(36)
}

function formatTime(value: string) {
  const date = new Date(value)
  return `${date.getMonth() + 1}-${date.getDate()} ${String(date.getHours()).padStart(2, '0')}:${String(
    date.getMinutes()
  ).padStart(2, '0')}`
}
</script>

<style scoped>
.app-chat {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 320px;
  gap: 18px;
  align-items: start;
}

.app-chat .conversation {
  min-width: 0;
  display: flex;
  flex-direction: column;
  height: calc(100vh - 140px);
  background: var(--surface);
  border: 1px solid var(--border);
  border-radius: var(--radius);
  box-shadow: var(--shadow);
  overflow: hidden;
}

.chat-head {
  padding: 12px 16px;
  border-bottom: 1px solid var(--border);
}

.head-text {
  min-width: 0;
}

.head-name {
  font-weight: 600;
  font-size: 14px;
}

.small {
  font-size: 12px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.messages {
  flex: 1;
  overflow-y: auto;
  padding: 18px 16px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.welcome {
  margin: auto;
  text-align: center;
  color: var(--text-muted);
}

.welcome h2 {
  margin: 0 0 6px;
  font-size: 18px;
  color: var(--text);
}

.msg {
  max-width: 82%;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.msg.user {
  align-self: flex-end;
  align-items: flex-end;
}

.msg-role {
  font-size: 11px;
  color: var(--text-muted);
}

.msg-body {
  padding: 10px 13px;
  border-radius: 12px;
  background: #f1f5fb;
  white-space: pre-wrap;
  word-break: break-word;
  line-height: 1.65;
  font-size: 13.5px;
}

:root[data-theme='dark'] .msg-body {
  background: #16223a;
}

.msg.user .msg-body {
  background: linear-gradient(135deg, #2563eb, #4f7cf5);
  color: #fff;
}

.caret {
  display: inline-block;
  width: 6px;
  height: 15px;
  margin-left: 2px;
  background: var(--primary);
  vertical-align: text-bottom;
  animation: blink 1s steps(2, start) infinite;
}

@keyframes blink {
  to {
    visibility: hidden;
  }
}

.citations {
  border: 1px dashed var(--border);
  border-radius: 10px;
  padding: 10px 12px;
  background: #f8fafc;
}

:root[data-theme='dark'] .citations {
  background: #0f1828;
}

.citations-title {
  font-size: 12px;
  color: var(--text-muted);
  margin-bottom: 8px;
}

.citation {
  font-size: 12.5px;
  margin-bottom: 8px;
}

.cite-index {
  color: var(--primary);
  margin-right: 6px;
}

.cite-doc {
  font-weight: 600;
  margin-right: 8px;
}

.cite-score {
  color: var(--text-muted);
  margin-left: 8px;
  font-size: 11.5px;
}

.cite-snippet {
  margin: 4px 0 0;
  color: var(--text-muted);
  line-height: 1.55;
}

.feedback {
  display: flex;
  gap: 8px;
}

.fb-btn {
  border: 1px solid var(--border);
  background: transparent;
  color: var(--text-muted);
  border-radius: 999px;
  font-size: 11.5px;
  padding: 2px 10px;
}

.fb-btn.active {
  border-color: var(--primary);
  color: var(--primary);
}

.variables {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(160px, 1fr));
  gap: 10px;
  padding: 10px 16px;
  border-top: 1px solid var(--border);
}

.variable label {
  display: block;
  font-size: 11.5px;
  color: var(--text-muted);
  margin-bottom: 4px;
}

.composer {
  border-top: 1px solid var(--border);
  padding: 12px 14px;
}

.file-row {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 8px;
}

.file-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 3px 10px;
  border-radius: 999px;
  background: #eef4fd;
  color: #2a5aa8;
  font-size: 12px;
}

.file-remove {
  border: none;
  background: none;
  color: inherit;
  font-size: 14px;
  line-height: 1;
  padding: 0;
}

.input-row {
  display: flex;
  gap: 10px;
  align-items: flex-end;
}

.chat-input {
  flex: 1;
  min-height: 62px;
}

.send-col {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.hidden-input {
  display: none;
}

.history {
  position: sticky;
  top: 76px;
  max-height: calc(100vh - 160px);
  overflow-y: auto;
}

.history-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 14px;
  border-bottom: 1px solid var(--border);
  font-size: 13px;
}

.log-item {
  padding: 12px 14px;
  border-bottom: 1px solid var(--border);
}

.log-q {
  font-size: 13px;
  font-weight: 500;
  margin-bottom: 4px;
}

.log-a {
  font-size: 12px;
  color: var(--text-muted);
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.log-foot {
  margin-top: 6px;
  gap: 6px;
}

@media (max-width: 1080px) {
  .app-chat {
    grid-template-columns: minmax(0, 1fr);
  }

  .history {
    position: static;
    max-height: none;
  }

  .app-chat .conversation {
    height: calc(100vh - 200px);
  }
}
</style>
