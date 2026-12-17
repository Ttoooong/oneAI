<template>
  <div class="chat-page">
    <aside class="sessions">
      <button class="btn btn-primary new-btn" @click="createSession">+ 新建对话</button>
      <ul class="session-list">
        <li v-for="item in sessions" :key="item.id">
          <button
            :class="['session-item', { active: item.id === currentSessionId }]"
            @click="openSession(item.id)"
          >
            <span class="session-title">{{ item.title || '未命名会话' }}</span>
            <span class="session-time">{{ formatTime(item.updatedAt) }}</span>
          </button>
        </li>
      </ul>
      <div v-if="!sessions.length" class="empty">暂无会话</div>
    </aside>

    <section class="conversation">
      <div v-if="error" class="alert alert-error">{{ error }}</div>

      <div ref="messageBox" class="messages">
        <div v-if="!messages.length" class="welcome">
          <h2>开始提问</h2>
          <p>选择知识库后提问，回答会标注引用来源。</p>
        </div>

        <div v-for="msg in messages" :key="msg.id" :class="['msg', msg.role]">
          <div class="msg-role">{{ msg.role === 'user' ? '我' : 'oneAI' }}</div>
          <div class="msg-body">{{ msg.content }}</div>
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
          <div v-if="msg.evidence && msg.evidence.length" class="evidence">
            <details>
              <summary>
                本体依据（{{ evidenceFactCount(msg.evidence) }} 条关系）
              </summary>
              <div v-for="(item, index) in msg.evidence" :key="item.traceId || index" class="evidence-item">
                <div class="evidence-seeds">
                  种子：{{ item.seedTitles.join('、') || '无' }}
                  <router-link
                    v-if="item.traceId"
                    class="evidence-link"
                    :to="`/ontology?section=trace&trace=${item.traceId}`"
                  >
                    查看推理路径
                  </router-link>
                </div>
                <ul v-if="item.facts.length" class="evidence-facts">
                  <li v-for="(fact, i) in item.facts" :key="i">{{ fact }}</li>
                </ul>
                <div v-else class="evidence-empty">仅命中实体，没有关系事实。</div>
              </div>
            </details>
          </div>
        </div>

        <div v-if="streaming" class="msg assistant">
          <div class="msg-role">oneAI</div>
          <div class="msg-body">
            {{ pendingText }}<span class="caret"></span>
          </div>
        </div>
      </div>

      <div class="composer">
        <div class="kb-picker">
          <label class="kb-check" v-for="kb in kbList" :key="kb.id">
            <input type="checkbox" :value="kb.id" v-model="selectedKbIds" />
            <span>{{ kb.name }}</span>
          </label>
          <span v-if="!kbList.length" class="no-kb">还没有知识库，将不使用引用</span>
          <template v-if="ontologySpaces.length">
            <span class="picker-divider">本体</span>
            <label v-for="space in ontologySpaces" :key="space.id" class="kb-check">
              <input type="checkbox" :value="space.id" v-model="selectedOntologyIds" />
              <span>{{ space.name }}</span>
            </label>
          </template>
        </div>
        <div class="input-row">
          <textarea
            v-model="input"
            class="textarea chat-input"
            rows="2"
            placeholder="输入你的问题，Ctrl+Enter 发送"
            @keydown.ctrl.enter="send"
          ></textarea>
          <button class="btn btn-primary send-btn" :disabled="!input.trim() || streaming" @click="send">
            <span v-if="streaming" class="spinner"></span>
            {{ streaming ? '生成中' : '发送' }}
          </button>
        </div>
      </div>
    </section>
  </div>
</template>

<script setup lang="ts">
import { nextTick, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ApiRequestError, get, getToken, post } from '@/api/client'
import { streamChat, type OntologyEvidence } from '@/api/sse'
import { ontologyApi, type OntologySpace } from '@/api/ontology'
import type { ChatMessage, ChatSession, Citation, KbView } from '@/api/types'

interface LocalMessage extends ChatMessage {
  citations?: Citation[]
  evidence?: OntologyEvidence[]
}

const route = useRoute()
const router = useRouter()

const sessions = ref<ChatSession[]>([])
const kbList = ref<KbView[]>([])
const selectedKbIds = ref<string[]>([])
const ontologySpaces = ref<OntologySpace[]>([])
const selectedOntologyIds = ref<string[]>([])
const messages = ref<LocalMessage[]>([])
const currentSessionId = ref<string>('')
const input = ref('')
const streaming = ref(false)
const pendingText = ref('')
const error = ref('')
const messageBox = ref<HTMLElement | null>(null)

onMounted(async () => {
  await Promise.all([loadSessions(), loadKbs(), loadOntologySpaces()])
  const routeSessionId = route.params.sessionId
  if (typeof routeSessionId === 'string' && routeSessionId) {
    await openSession(routeSessionId)
  } else {
    await createSession()
  }
})

watch(messages, () => scrollToBottom(), { deep: true })

async function loadSessions() {
  try {
    sessions.value = await get<ChatSession[]>('/chat/sessions')
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '加载会话失败'
  }
}

async function loadKbs() {
  try {
    kbList.value = await get<KbView[]>('/knowledge-bases')
    if (!selectedKbIds.value.length && kbList.value.length) {
      selectedKbIds.value = [kbList.value[0].id]
    }
  } catch {
    kbList.value = []
  }
}

async function loadOntologySpaces() {
  try {
    ontologySpaces.value = await ontologyApi.spaces()
  } catch {
    ontologySpaces.value = []
  }
}

async function createSession() {
  error.value = ''
  try {
    const session = await post<ChatSession>('/chat/sessions', { title: '新会话' })
    sessions.value = await get<ChatSession[]>('/chat/sessions')
    currentSessionId.value = session.id
    messages.value = []
    router.replace(`/chat/${session.id}`)
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '创建会话失败'
  }
}

async function openSession(sessionId: string) {
  error.value = ''
  currentSessionId.value = sessionId
  router.replace(`/chat/${sessionId}`)
  try {
    const history = await get<ChatMessage[]>(`/chat/sessions/${sessionId}/messages`)
    messages.value = history.map((item) => ({ ...item }))
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '加载历史消息失败'
  }
}

async function send() {
  const text = input.value.trim()
  if (!text || streaming.value) {
    return
  }
  if (!currentSessionId.value) {
    await createSession()
  }

  error.value = ''
  input.value = ''
  streaming.value = true
  pendingText.value = ''

  const userMessage: LocalMessage = {
    id: `local-${Date.now()}`,
    role: 'user',
    content: text,
    createdAt: new Date().toISOString()
  }
  messages.value = [...messages.value, userMessage]

  let citations: Citation[] = []
  let evidence: OntologyEvidence[] = []
  try {
    await streamChat(
      '/api/v1/chat/completions',
      {
        sessionId: currentSessionId.value,
        knowledgeBaseIds: selectedKbIds.value,
        ontologySpaceIds: selectedOntologyIds.value,
        message: text
      },
      getToken(),
      {
        onCitations: (payload) => {
          citations = (payload as Citation[]) || []
        },
        onOntology: (payload) => {
          evidence = payload || []
        },
        onDelta: (delta) => {
          pendingText.value += delta
        },
        onError: (message) => {
          error.value = message
        }
      }
    )

    if (pendingText.value) {
      messages.value = [
        ...messages.value,
        {
          id: `local-ans-${Date.now()}`,
          role: 'assistant',
          content: pendingText.value,
          createdAt: new Date().toISOString(),
          citations,
          evidence
        }
      ]
    }
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '生成回答失败'
  } finally {
    streaming.value = false
    pendingText.value = ''
    await loadSessions()
  }
}

function evidenceFactCount(items: OntologyEvidence[]) {
  return items.reduce((sum, item) => sum + (item.facts?.length || 0), 0)
}

function scrollToBottom() {
  nextTick(() => {
    if (messageBox.value) {
      messageBox.value.scrollTop = messageBox.value.scrollHeight
    }
  })
}

function formatTime(value: string) {
  if (!value) {
    return ''
  }
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '' : date.toLocaleString('zh-CN', { hour12: false })
}
</script>

<style scoped>
.chat-page {
  display: flex;
  gap: 20px;
  /* 减去主内容区上下内边距，避免页面出现多余纵向滚动 */
  height: calc(100vh - 104px);
  min-height: 480px;
}

@media (max-width: 960px) {
  .chat-page {
    flex-direction: column;
    height: auto;
  }

  .sessions {
    width: 100%;
  }
}

.sessions {
  width: 220px;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.new-btn {
  width: 100%;
}

.session-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
  overflow-y: auto;
}

.session-item {
  width: 100%;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  padding: 8px 10px;
  border: 1px solid transparent;
  border-radius: 8px;
  background: transparent;
  text-align: left;
}

.session-item:hover {
  background: var(--surface-muted);
}

.session-item.active {
  background: var(--primary-soft);
  border-color: var(--primary-soft-strong);
}

.session-title {
  font-size: 13px;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.session-time {
  font-size: 11px;
  color: var(--text-muted);
}

.conversation {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.messages {
  flex: 1;
  overflow-y: auto;
  padding-right: 4px;
}

.welcome {
  padding: 60px 20px;
  text-align: center;
  color: var(--text-muted);
}

.msg {
  margin-bottom: 16px;
}

.msg-role {
  font-size: 12px;
  color: var(--text-muted);
  margin-bottom: 4px;
}

.msg-body {
  padding: 10px 14px;
  border-radius: 10px;
  background: var(--surface);
  border: 1px solid var(--border);
  white-space: pre-wrap;
  word-break: break-word;
}

.msg.user .msg-body {
  background: var(--primary-soft);
  border-color: var(--primary-soft-strong);
}

.caret {
  display: inline-block;
  width: 7px;
  height: 15px;
  background: var(--primary);
  vertical-align: -2px;
  animation: blink 1s steps(2, start) infinite;
}

@keyframes blink {
  to {
    visibility: hidden;
  }
}

.citations {
  margin-top: 8px;
  padding: 10px 12px;
  border: 1px dashed var(--border);
  border-radius: 8px;
  background: var(--surface-muted);
}

.citations-title {
  font-size: 12px;
  color: var(--text-muted);
  margin-bottom: 6px;
}

.citation {
  font-size: 12px;
  margin-bottom: 6px;
}

.cite-index {
  color: var(--primary);
  font-weight: 600;
  margin-right: 6px;
}

.cite-score {
  margin-left: 8px;
  color: var(--text-muted);
}

.cite-snippet {
  margin: 4px 0 0;
  color: var(--text-muted);
}

.composer {
  border-top: 1px solid var(--border);
  padding-top: 12px;
}

.kb-picker {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 10px;
}

.picker-divider {
  padding-left: 12px;
  border-left: 1px solid var(--border);
  font-size: 11px;
  color: var(--text-subtle);
  letter-spacing: 0.08em;
}

.kb-check {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 13px;
  color: var(--text-muted);
  cursor: pointer;
}

.no-kb {
  font-size: 12px;
  color: var(--text-muted);
}

.input-row {
  display: flex;
  gap: 10px;
  align-items: flex-end;
}

.chat-input {
  min-height: 62px;
}

.send-btn {
  height: 62px;
  flex-shrink: 0;
}

@media (max-width: 860px) {
  .chat-page {
    flex-direction: column;
    height: auto;
  }

  .sessions {
    width: 100%;
    max-height: 160px;
  }
}
.evidence {
  margin-top: 10px;
  font-size: 12.5px;
  color: var(--text-muted);
}

.evidence summary {
  cursor: pointer;
  color: var(--text-muted);
}

.evidence-item {
  margin-top: 8px;
  padding: 10px 12px;
  border-radius: var(--radius-sm);
  background: var(--surface-muted);
}

.evidence-seeds {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 6px;
}

.evidence-link {
  margin-left: auto;
  font-size: 11.5px;
  color: var(--primary-text);
  text-decoration: none;
}

.evidence-link:hover {
  text-decoration: underline;
}

.evidence-facts {
  margin: 0;
  padding-left: 18px;
  line-height: 1.7;
}

.evidence-empty {
  font-size: 12px;
  color: var(--text-subtle);
}
</style>
