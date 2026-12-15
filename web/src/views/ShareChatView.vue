<template>
  <div class="share-page">
    <div class="share-card">
      <header class="share-head">
        <div class="brand">
          <span class="logo">oA</span>
          <div>
            <div class="app-name">{{ info?.appName || 'oneAI 应用' }}</div>
            <div class="app-sub">{{ info?.description || '基于知识库的智能助手' }}</div>
          </div>
        </div>
      </header>

      <div v-if="error" class="alert alert-error">{{ error }}</div>

      <div v-if="!info" class="state">加载中…</div>

      <form v-else-if="!unlocked" class="password-gate" @submit.prevent="unlock">
        <h2>该分享已设置访问密码</h2>
        <p class="muted">请输入访问密码后开始对话。</p>
        <div class="row">
          <input v-model="password" class="input" type="password" placeholder="访问密码" autofocus />
          <button class="btn btn-primary" type="submit" :disabled="checking || !password">
            {{ checking ? '校验中…' : '进入' }}
          </button>
        </div>
      </form>

      <template v-else>
        <div ref="messageBox" class="messages">
          <div v-if="info.openingMessage && !messages.length" class="msg assistant">
            <div class="msg-role">{{ info.appName }}</div>
            <div class="msg-body">{{ info.openingMessage }}</div>
          </div>
          <div v-if="!messages.length && !info.openingMessage" class="state">
            你好，有什么可以帮你？
          </div>

          <div v-for="(msg, index) in messages" :key="index" :class="['msg', msg.role]">
            <div class="msg-role">{{ msg.role === 'user' ? '我' : info.appName }}</div>
            <div class="msg-body">{{ msg.content }}</div>
            <div v-if="msg.citations && msg.citations.length" class="citations">
              <div v-for="(cite, citeIndex) in msg.citations" :key="citeIndex" class="citation">
                <span class="cite-index">[{{ citeIndex + 1 }}]</span>
                <span>{{ cite.documentName }}</span>
                <span v-if="cite.pageNo" class="muted">第 {{ cite.pageNo }} 页</span>
                <span class="muted">相似度 {{ cite.score.toFixed(3) }}</span>
              </div>
            </div>
            <div v-if="msg.role === 'assistant' && msg.logId" class="feedback">
              <button
                :class="['btn btn-sm', msg.feedback === 1 ? 'active' : '']"
                title="有帮助"
                @click="feedback(index, 1)"
              >👍</button>
              <button
                :class="['btn btn-sm', msg.feedback === -1 ? 'active' : '']"
                title="没帮助"
                @click="feedback(index, -1)"
              >👎</button>
            </div>
          </div>

          <div v-if="streaming" class="msg assistant">
            <div class="msg-role">{{ info.appName }}</div>
            <div class="msg-body">{{ pendingText }}<span class="caret"></span></div>
          </div>
        </div>

        <div class="composer">
          <textarea
            v-model="input"
            class="textarea"
            rows="2"
            placeholder="输入你的问题，Ctrl+Enter 发送"
            @keydown.ctrl.enter.prevent="send"
          ></textarea>
          <button class="btn btn-primary send" :disabled="!input.trim() || streaming" @click="send">
            {{ streaming ? '生成中…' : '发送' }}
          </button>
        </div>
      </template>

      <footer class="share-foot">由 oneAI 提供支持</footer>
    </div>
  </div>
</template>

<script setup lang="ts">
import { nextTick, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { fetchPublicShare, submitShareFeedback, verifySharePassword } from '@/api/publicShare'
import { streamChat } from '@/api/sse'
import type { Citation, PublicShare } from '@/api/types'

interface ShareMessage {
  role: 'user' | 'assistant'
  content: string
  citations?: Citation[]
  logId?: string
  feedback?: number
}

const route = useRoute()
const token = String(route.params.token || '')
const info = ref<PublicShare | null>(null)
const unlocked = ref(false)
const password = ref('')
const checking = ref(false)
const messages = ref<ShareMessage[]>([])
const input = ref('')
const streaming = ref(false)
const pendingText = ref('')
const pendingCitations = ref<Citation[]>([])
const error = ref('')
const messageBox = ref<HTMLElement | null>(null)

onMounted(async () => {
  try {
    info.value = await fetchPublicShare(token)
    unlocked.value = !info.value.requirePassword
  } catch (err) {
    error.value = (err as Error).message
  }
})

watch(messages, () => scrollToBottom(), { deep: true })

async function unlock() {
  checking.value = true
  error.value = ''
  try {
    info.value = await verifySharePassword(token, password.value)
    unlocked.value = true
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    checking.value = false
  }
}

async function send() {
  const text = input.value.trim()
  if (!text || streaming.value) {
    return
  }
  error.value = ''
  input.value = ''
  streaming.value = true
  pendingText.value = ''
  pendingCitations.value = []
  messages.value = [...messages.value, { role: 'user', content: text }]

  const history = messages.value
    .slice(0, -1)
    .slice(-10)
    .map((item) => ({ role: item.role, content: item.content }))

  let logId = ''
  try {
    await streamChat(
      `/api/v1/public/shares/${token}/chat`,
      { message: text, history },
      null,
      {
        onCitations: (payload) => {
          pendingCitations.value = (payload as Citation[]) || []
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
      },
      undefined,
      password.value ? { 'X-Share-Password': password.value } : undefined
    )

    if (pendingText.value) {
      messages.value = [
        ...messages.value,
        {
          role: 'assistant',
          content: pendingText.value,
          citations: pendingCitations.value,
          logId
        }
      ]
    }
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    streaming.value = false
    pendingText.value = ''
  }
}

async function feedback(index: number, value: number) {
  const message = messages.value[index]
  if (!message?.logId) {
    return
  }
  try {
    const next = message.feedback === value ? 0 : value
    await submitShareFeedback(token, password.value, message.logId, next)
    messages.value[index] = { ...message, feedback: next }
  } catch (err) {
    error.value = (err as Error).message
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
.share-page {
  min-height: 100vh;
  padding: 32px 16px;
  background: linear-gradient(180deg, #eef4ff 0%, #f7f9fc 45%, #f7f9fc 100%);
  display: flex;
  justify-content: center;
  align-items: flex-start;
}

.share-card {
  width: min(860px, 100%);
  min-height: 560px;
  max-height: calc(100vh - 64px);
  display: flex;
  flex-direction: column;
  background: #fff;
  border: 1px solid var(--border);
  border-radius: 16px;
  box-shadow: 0 18px 50px rgba(15, 23, 42, 0.08);
  padding: 20px 22px;
}

.share-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-bottom: 14px;
  border-bottom: 1px solid var(--border);
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
}

.logo {
  width: 36px;
  height: 36px;
  border-radius: 10px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  font-size: 13px;
  font-weight: 700;
  background: linear-gradient(135deg, #3b82f6, #6366f1);
}

.app-name {
  font-size: 15px;
  font-weight: 600;
}

.app-sub {
  font-size: 12px;
  color: var(--text-muted);
}

.state {
  padding: 48px 12px;
  text-align: center;
  color: var(--text-muted);
}

.password-gate {
  padding: 48px 12px;
  text-align: center;
}

.password-gate h2 {
  margin: 0 0 6px;
  font-size: 17px;
}

.password-gate .row {
  display: flex;
  gap: 10px;
  max-width: 380px;
  margin: 18px auto 0;
}

.messages {
  flex: 1;
  overflow-y: auto;
  padding: 16px 2px;
}

.msg {
  margin-bottom: 14px;
}

.msg-role {
  font-size: 12px;
  color: var(--text-muted);
  margin-bottom: 4px;
}

.msg-body {
  display: inline-block;
  max-width: 100%;
  padding: 10px 14px;
  border-radius: 10px;
  background: #f5f7fb;
  border: 1px solid var(--border);
  white-space: pre-wrap;
  word-break: break-word;
}

.msg.user .msg-body {
  background: #eaf1fd;
  border-color: #c9dcfb;
}

.citations {
  margin-top: 6px;
  font-size: 12px;
  color: var(--text-muted);
}

.citation {
  display: flex;
  gap: 8px;
  align-items: center;
}

.cite-index {
  color: var(--primary);
  font-weight: 600;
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
  display: flex;
  gap: 10px;
  align-items: flex-end;
  border-top: 1px solid var(--border);
  padding-top: 12px;
}

.composer .textarea {
  flex: 1;
  min-height: 56px;
}

.send {
  height: 56px;
  flex-shrink: 0;
}

.share-foot {
  text-align: center;
  font-size: 11px;
  color: var(--text-muted);
  padding-top: 10px;
}

.caret {
  display: inline-block;
  width: 6px;
  height: 14px;
  margin-left: 2px;
  background: var(--primary);
  vertical-align: -2px;
  animation: blink 1s steps(2, start) infinite;
}

@keyframes blink {
  to {
    visibility: hidden;
  }
}

@media (max-width: 640px) {
  .share-page {
    padding: 0;
  }

  .share-card {
    min-height: 100vh;
    max-height: none;
    border-radius: 0;
    border: none;
  }
}
</style>
