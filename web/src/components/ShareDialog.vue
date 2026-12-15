<template>
  <div v-if="open" class="overlay" @click.self="$emit('close')">
    <div class="dialog card">
      <div class="dialog-head">
        <div>
          <h2 class="dialog-title">发布「{{ app.name }}」</h2>
          <p class="dialog-sub">生成免登录分享链接、访问密码与网页嵌入代码。</p>
        </div>
        <button class="btn btn-sm" @click="$emit('close')">关闭</button>
      </div>

      <div v-if="error" class="alert alert-error">{{ error }}</div>
      <div v-if="notice" class="alert alert-success">{{ notice }}</div>

      <div class="create-grid">
        <input v-model="name" class="input" maxlength="128" placeholder="链接名称，例如 官网客服" />
        <input v-model="password" class="input" type="password" maxlength="64" placeholder="访问密码（可选）" />
        <input v-model.number="expireDays" class="input" type="number" min="0" placeholder="有效天数（可选）" />
        <button class="btn btn-primary" :disabled="creating" @click="create">
          {{ creating ? '创建中...' : '创建分享链接' }}
        </button>
      </div>

      <div v-if="!shares.length" class="empty">还没有分享链接。创建后即可把链接发给外部用户或嵌入网站。</div>
      <div v-for="share in shares" :key="share.id" class="share-item">
        <div class="share-head">
          <strong>{{ share.name }}</strong>
          <span :class="['tag', share.enabled ? 'tag-ok' : 'tag-off']">
            {{ share.enabled ? '已启用' : '已停用' }}
          </span>
          <span v-if="share.requirePassword" class="tag">需要密码</span>
          <span class="space" />
          <span class="muted">访问 {{ share.accessCount }} 次</span>
          <button class="btn btn-sm" @click="toggle(share)">{{ share.enabled ? '停用' : '启用' }}</button>
          <button class="btn btn-sm btn-danger" @click="remove(share)">删除</button>
        </div>
        <div class="share-link">
          <code>{{ linkOf(share) }}</code>
          <button class="btn btn-sm" @click="copy(linkOf(share))">复制链接</button>
          <RouterLink :to="`/share/${share.token}`" target="_blank" class="btn btn-sm">预览</RouterLink>
        </div>
        <details class="embed">
          <summary>嵌入到网站</summary>
          <code>{{ embedOf(share) }}</code>
          <button class="btn btn-sm" @click="copy(embedOf(share))">复制代码</button>
        </details>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import { studioApi } from '@/api/studio'
import type { AppShare, StudioApp } from '@/api/types'

const props = defineProps<{ open: boolean; app: StudioApp }>()
defineEmits<{ (event: 'close'): void }>()

const shares = ref<AppShare[]>([])
const name = ref('')
const password = ref('')
const expireDays = ref<number | null>(null)
const creating = ref(false)
const error = ref('')
const notice = ref('')

watch(
  () => props.open,
  async (open) => {
    if (open) {
      name.value = ''
      password.value = ''
      expireDays.value = null
      notice.value = ''
      await load()
    }
  }
)

async function load() {
  error.value = ''
  try {
    shares.value = await studioApi.shares(props.app.id)
  } catch (err) {
    error.value = (err as Error).message
  }
}

async function create() {
  creating.value = true
  error.value = ''
  notice.value = ''
  try {
    const expiresAt = expireDays.value && expireDays.value > 0
      ? new Date(Date.now() + expireDays.value * 86_400_000).toISOString()
      : undefined
    await studioApi.createShare(props.app.id, {
      name: name.value.trim() || undefined,
      password: password.value || undefined,
      expiresAt
    })
    notice.value = '分享链接已创建'
    name.value = ''
    password.value = ''
    expireDays.value = null
    await load()
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    creating.value = false
  }
}

async function toggle(share: AppShare) {
  try {
    await studioApi.updateShare(props.app.id, share.id, { enabled: !share.enabled })
    await load()
  } catch (err) {
    error.value = (err as Error).message
  }
}

async function remove(share: AppShare) {
  if (!window.confirm(`确定删除分享链接「${share.name}」？删除后该链接立即失效。`)) {
    return
  }
  try {
    await studioApi.deleteShare(props.app.id, share.id)
    await load()
  } catch (err) {
    error.value = (err as Error).message
  }
}

function linkOf(share: AppShare) {
  const origin = typeof window === 'undefined' ? '' : window.location.origin
  return `${origin}/share/${share.token}`
}

function embedOf(share: AppShare) {
  const origin = typeof window === 'undefined' ? '' : window.location.origin
  return `<script src="${origin}/api/v1/public/shares/${share.token}/embed.js"><\/script>`
}

async function copy(text: string) {
  try {
    await navigator.clipboard.writeText(text)
    notice.value = '已复制到剪贴板'
  } catch {
    notice.value = '复制失败，请手动选择文本'
  }
}
</script>

<style scoped>
.overlay {
  position: fixed;
  inset: 0;
  z-index: 60;
  background: rgba(15, 23, 42, 0.45);
  display: flex;
  align-items: flex-start;
  justify-content: center;
  padding: 60px 20px;
  overflow-y: auto;
}

.dialog {
  width: min(760px, 100%);
  padding: 22px 24px;
}

.dialog-head {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  margin-bottom: 16px;
}

.dialog-title {
  margin: 0;
  font-size: 18px;
}

.dialog-sub {
  margin: 4px 0 0;
  font-size: 13px;
  color: var(--text-muted);
}

.create-grid {
  display: grid;
  grid-template-columns: 1.4fr 1fr 100px auto;
  gap: 10px;
  margin-bottom: 18px;
}

.share-item {
  border: 1px solid var(--border);
  border-radius: 10px;
  padding: 14px;
  margin-bottom: 12px;
  background: #fff;
}

.share-head {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}

.share-link {
  display: flex;
  gap: 8px;
  align-items: center;
  margin-bottom: 8px;
}

.share-link code {
  flex: 1;
  min-width: 0;
  padding: 6px 8px;
  background: #f7f9fc;
  border: 1px solid var(--border);
  border-radius: 6px;
  font-size: 12px;
  overflow-wrap: anywhere;
}

.embed code {
  display: block;
  margin: 8px 0;
  padding: 8px 10px;
  background: #f7f9fc;
  border: 1px solid var(--border);
  border-radius: 6px;
  font-size: 12px;
  overflow-wrap: anywhere;
}

.tag-ok {
  background: #e8f7ee;
  color: #15803d;
}

.tag-off {
  background: #f1f5f9;
  color: #64748b;
}

@media (max-width: 700px) {
  .create-grid {
    grid-template-columns: 1fr;
  }
}
</style>
