<template>
  <div class="app-chat">
    <header class="chat-head card card-pad">
      <div class="head-left">
        <span class="app-icon">{{ (app?.name || 'A').slice(0, 1) }}</span>
        <div>
          <div class="app-name">{{ app?.name || '对话应用' }}</div>
          <div class="muted app-desc">{{ app?.description || '基于知识库的智能助手' }}</div>
        </div>
      </div>
      <div class="head-actions">
        <RouterLink to="/apps" class="btn btn-sm">返回列表</RouterLink>
        <RouterLink v-if="app" :to="`/agents/${app.id}`" class="btn btn-sm">配置</RouterLink>
      </div>
    </header>

    <div v-if="error" class="alert alert-error">{{ error }}</div>

    <section class="conversation">
      <div ref="messageBox" class="messages">
        <div v-if="openingMessage && !messages.length" class="msg assistant">
          <div class="msg-role">{{ app?.name }}</div>
          <div class="msg-body">{{ openingMessage }}</div>
        </div>
        <div v-if="!messages.length && !openingMessage" class="empty">开始提问吧，回答会标注引用来源。</div>

        <div v-for="(msg, index) in messages" :key="index" :class="['msg', msg.role]">
          <div class="msg-role">{{ msg.role === 'user' ? '我' : app?.name || '助手' }}</div>
          <div class="msg-body">{{ msg.content }}</div>
          <div v-if="msg.citations && msg.citations.length" class="citations">
            <div v-for="(cite, citeIndex) in msg.citations" :key="citeIndex" class="citation">
              <span class="cite-index">[{{ citeIndex + 1 }}]</span>
              <span>{{ cite.documentName }}</span>
              <span v-if="cite.pageNo" class="muted">第 {{ cite.pageNo }} 页</span>
              <span class="muted">相似度 {{ cite.score.toFixed(3) }}</span>
              <p class="cite-snippet">{{ cite.snippet }}</p>
            </div>
          </div>
          <div v-if="msg.role === 'assistant' && msg.logId" class="feedback">
            <button :class="['btn btn-sm', msg.feedback === 1 ? 'active' : '']" title="有帮助" @click="feedback(index, 1)">👍</button>
            <button :class="['btn btn-sm', msg.feedback === -1 ? 'active' : '']" title="没帮助" @click="feedback(index, -1)">👎</button>
          </div>
        </div>

        <div v-if="streaming" class="msg assistant">
          <div class="msg-role">{{ app?.name || '助手' }}</div>
          <div class="msg-body">{{ pendingText }}<span class="caret"></span></div>
        </div>
      </div>

      <div class="composer">
        <div v-if="variableKeys.length" class="variables">
          <label v-for="key in variableKeys" :key="key" class="var-field">
            <span class="muted">{{ key }}</span>
            <input v-model="variableValues[key]" class="input" :placeholder="defaultVariables[key]" />
          </label>
        </div>
        <div class="kb-picker">
          <label v-for="kb in kbList" :key="kb.id" class="kb-check">
            <input v-model="selectedKbIds" type="checkbox" :value="kb.id" />
            <span>{{ kb.name }}</span>
          </label>
          <span v-if="!kbList.length" class="muted">暂无知识库，回答不会带引用</span>
        </div>
        <div class="input-row">
          <textarea
            v-model="input"
            class="textarea"
            rows="2"
            placeholder="输入你的问题，Ctrl+Enter 发送"
            @keydown.ctrl.enter.prevent="send"
          ></textarea>
          <button class="btn btn-primary send" :disabled="!input.trim() || streaming || !app" @click="send">
            {{ streaming ? '生成中…' : '发送' }}
          </button>
        </div>
        <div class="file-row">
          <input ref="fileInput" type="file" multiple class="input file-input" @change="onFileChange" />
          <span v-if="uploadingFiles" class="muted">上传中…</span>
          <span v-for="file in uploadedFiles" :key="file.fileId" class="tag tag-ok">
            {{ file.name }}
            <button class="remove-file" type="button" @click="removeFile(file.fileId)">×</button>
          </span>
          <span v-if="uploadedFiles.length" class="muted">文件内容会随下一条消息一起发送</span>
        </div>
      </div>
    </section>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import { ApiRequestError, get, getToken, uploadFile } from '@/api/client'
import { appCompletionUrl, studioApi } from '@/api/studio'
import { streamChat } from '@/api/sse'
import type { Citation, KbView, StudioApp } from '@/api/types'

interface LocalMessage {
  role: 'user' | 'assistant'
  content: string
  citations?: Citation[]
  logId?: string
  feedback?: number
}

const route = useRoute()
const appId = String(route.params.appId || '')
const app = ref<StudioApp | null>(null)
const kbList = ref<KbView[]>([])
const selectedKbIds = ref<string[]>([])
const messages = ref<LocalMessage[]>([])
const input = ref('')
const streaming = ref(false)
const pendingText = ref('')
const error = ref('')
const messageBox = ref<HTMLElement | null>(null)

const openingMessage = computed(() => String(app.value?.config?.openingMessage || ''))
const defaultVariables = computed<Record<string, string>>(
  () => (app.value?.config?.variables as Record<string, string>) || {}
)
const variableKeys = computed(() => Object.keys(defaultVariables.value))
const variableValues = reactive<Record<string, string>>({})
const uploadedFiles = ref<{ fileId: string; name: string }[]>([])
const uploadingFiles = ref(false)
const fileInput = ref<HTMLInputElement | null>(null)

onMounted(async () => {
  try {
    app.value = await studioApi.app(appId)
    const configured = app.value.config?.knowledgeBaseIds
    if (Array.isArray(configured)) {
      selectedKbIds.value = configured.map((item) => String(item))
    }
    for (const [key, value] of Object.entries(defaultVariables.value)) {
      variableValues[key] = String(value ?? '')
    }
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '加载应用失败'
  }
  try {
    kbList.value = await get<KbView[]>('/knowledge-bases')
  } catch {
    kbList.value = []
  }
})

async function onFileChange(event: Event) {
  const target = event.target as HTMLInputElement
  const files = Array.from(target.files || [])
  if (!files.length) {
    return
  }
  uploadingFiles.value = true
  error.value = ''
  try {
    for (const file of files) {
      const uploaded = await uploadFile(file)
      uploadedFiles.value = [...uploadedFiles.value, { fileId: uploaded.fileId, name: uploaded.filename }]
    }
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '文件上传失败'
  } finally {
    uploadingFiles.value = false
    if (fileInput.value) {
      fileInput.value.value = ''
    }
  }
}

function removeFile(fileId: string) {
  uploadedFiles.value = uploadedFiles.value.filter((item) => item.fileId !== fileId)
}

watch(messages, () => scrollToBottom(), { deep: true })

async function send() {
  const text = input.value.trim()
  if (!text || streaming.value || !app.value) {
    return
  }
  error.value = ''
  input.value = ''
  streaming.value = true
  pendingText.value = ''
  messages.value = [...messages.value, { role: 'user', content: text }]

  let citations: Citation[] = []
  let logId = ''
  try {
    await streamChat(
      appCompletionUrl(appId),
      {
        message: text,
        history: messages.value.slice(0, -1).map((item) => ({ role: item.role, content: item.content })),
        knowledgeBaseIds: selectedKbIds.value,
        variables: { ...variableValues },
        fileIds: uploadedFiles.value.map((item) => item.fileId)
      },
      getToken(),
      {
        onCitations: (payload) => {
          citations = (payload as Citation[]) || []
        },
        onDelta: (delta) => {
          pendingText.value += delta
        },
        onLogId: (value) => {
          logId = value
        },
        onError: (message) => {
          error.value = message
        }
      }
    )
    if (pendingText.value) {
      messages.value = [...messages.value, {
        role: 'assistant',
        content: pendingText.value,
        citations,
        logId: logId || undefined
      }]
    }
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '生成回答失败'
  } finally {
    streaming.value = false
    pendingText.value = ''
    uploadedFiles.value = []
  }
}

async function feedback(index: number, value: number) {
  const target = messages.value[index]
  if (!target?.logId) {
    return
  }
  try {
    await studioApi.feedback(target.logId, value)
    target.feedback = value
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '提交反馈失败'
  }
}

function scrollToBottom() {
  nextTick(() => {
    if (messageBox.value) {
      messageBox.value.scrollTop = messageBox.value.scrollHeight
    }
  })
}
</script>

<style scoped>
.app-chat {
  display: flex;
  flex-direction: column;
  gap: 14px;
  height: calc(100vh - 104px);
  min-height: 520px;
}

.chat-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.head-left {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.app-icon {
  width: 38px;
  height: 38px;
  border-radius: 10px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-weight: 700;
  color: #fff;
  background: linear-gradient(135deg, #3b82f6, #6366f1);
  flex-shrink: 0;
}

.app-name {
  font-size: 15px;
  font-weight: 600;
}

.app-desc {
  font-size: 12px;
}

.head-actions {
  display: flex;
  gap: 8px;
}

.conversation {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.messages {
  flex: 1;
  overflow-y: auto;
  padding-right: 4px;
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
  background: #eaf1fd;
  border-color: #c9dcfb;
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
  background: #fafbfc;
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

.cite-snippet {
  margin: 4px 0 0;
  color: #4a5462;
}

.feedback {
  margin-top: 6px;
  display: flex;
  gap: 6px;
}

.feedback .active {
  border-color: var(--primary);
  color: var(--primary);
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
  font-size: 13px;
}

.variables {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 10px;
}

.var-field {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
}

.var-field .input {
  height: 30px;
  max-width: 180px;
  font-size: 12px;
}

.file-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-top: 8px;
}

.file-input {
  max-width: 260px;
  height: 30px;
  padding: 4px 8px;
  font-size: 12px;
}

.remove-file {
  border: none;
  background: transparent;
  color: inherit;
  padding: 0 0 0 4px;
  cursor: pointer;
}

.kb-check {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: var(--text-muted);
  cursor: pointer;
}

.input-row {
  display: flex;
  gap: 10px;
  align-items: flex-end;
}

.send {
  height: 62px;
  flex-shrink: 0;
}

@media (max-width: 860px) {
  .app-chat {
    height: auto;
  }
}
</style>
