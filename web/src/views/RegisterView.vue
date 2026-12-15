<template>
  <form @submit.prevent="submit">
    <div v-if="error" class="alert alert-error">{{ error }}</div>
    <div v-if="invite" :class="['alert', invite.valid ? 'alert-info' : 'alert-error']">
      <template v-if="invite.valid">
        你将加入「{{ invite.tenantName }}」，角色：{{ invite.role === 'ADMIN' ? '管理员' : '成员' }}
      </template>
      <template v-else>{{ invite.reason || '邀请链接不可用' }}</template>
    </div>
    <div class="field">
      <label for="email">邮箱</label>
      <input id="email" v-model="email" class="input" type="email" autocomplete="username" required />
      <p v-if="invite?.email" class="hint">该邀请限定邮箱：{{ invite.email }}</p>
    </div>
    <div class="field">
      <label for="password">密码</label>
      <input
        id="password"
        v-model="password"
        class="input"
        type="password"
        autocomplete="new-password"
        minlength="8"
        required
      />
      <p class="hint">至少 8 位</p>
    </div>
    <div v-if="!joinMode" class="field">
      <label for="tenant">工作空间名称</label>
      <input id="tenant" v-model="tenantName" class="input" type="text" maxlength="64" required />
    </div>
    <button class="btn btn-primary block" type="submit" :disabled="loading || (invite !== null && !invite.valid)">
      <span v-if="loading" class="spinner"></span>
      {{ loading ? '注册中...' : joinMode ? '注册并加入工作空间' : '注册并创建工作空间' }}
    </button>
    <p class="switch">
      已有账号？<RouterLink to="/login">返回登录</RouterLink>
    </p>
  </form>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { ApiRequestError, get } from '@/api/client'
import { useAuthStore } from '@/stores/auth'
import type { InvitePreview } from '@/api/types'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()

const inviteToken = typeof route.query.invite === 'string' ? route.query.invite : ''
const invite = ref<InvitePreview | null>(null)
const joinMode = computed(() => Boolean(inviteToken))
const email = ref('')
const password = ref('')
const tenantName = ref('')
const error = ref('')
const loading = ref(false)

onMounted(async () => {
  if (!inviteToken) {
    return
  }
  try {
    invite.value = await get<InvitePreview>(`/public/invites/${inviteToken}`, {})
    if (invite.value.email) {
      email.value = invite.value.email
    }
  } catch {
    invite.value = { tenantName: '', email: null, role: 'MEMBER', valid: false, reason: '邀请链接无效', expiresAt: null }
  }
})

async function submit() {
  error.value = ''
  loading.value = true
  try {
    await auth.register(email.value.trim(), password.value, tenantName.value.trim(),
      inviteToken || undefined)
    router.replace('/chat')
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '注册失败，请稍后重试'
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.block {
  width: 100%;
}

.hint {
  margin: 6px 0 0;
  font-size: 12px;
  color: var(--text-muted);
}

.switch {
  margin: 16px 0 0;
  text-align: center;
  font-size: 13px;
  color: var(--text-muted);
}
</style>
