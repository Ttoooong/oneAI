<template>
  <form @submit.prevent="submit">
    <div v-if="error" class="alert alert-error">{{ error }}</div>
    <div v-if="invitePreview" class="alert alert-info">
      你正在加入「{{ invitePreview.tenantName }}」，角色：{{ invitePreview.role === 'ADMIN' ? '管理员' : '成员' }}
    </div>
    <div class="field">
      <label for="email">邮箱</label>
      <input id="email" v-model="email" class="input" type="email" autocomplete="username" required />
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
    <div v-if="!inviteToken" class="field">
      <label for="tenant">工作空间名称</label>
      <input id="tenant" v-model="tenantName" class="input" type="text" maxlength="64" required />
    </div>
    <button class="btn btn-primary block" type="submit" :disabled="loading">
      <span v-if="loading" class="spinner"></span>
      {{ loading ? '注册中...' : inviteToken ? '注册并加入工作空间' : '注册并创建工作空间' }}
    </button>
    <p class="switch">
      已有账号？<RouterLink to="/login">返回登录</RouterLink>
    </p>
  </form>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { ApiRequestError } from '@/api/client'
import { workspaceApi } from '@/api/workspace'
import { useAuthStore } from '@/stores/auth'
import type { InvitePreview } from '@/api/types'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()

const email = ref('')
const password = ref('')
const tenantName = ref('')
const inviteToken = ref(typeof route.query.invite === 'string' ? route.query.invite : '')
const invitePreview = ref<InvitePreview | null>(null)
const error = ref('')
const loading = ref(false)

onMounted(async () => {
  if (!inviteToken.value) {
    return
  }
  try {
    invitePreview.value = await workspaceApi.previewInvite(inviteToken.value)
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '邀请链接无效'
  }
})

async function submit() {
  error.value = ''
  loading.value = true
  try {
    await auth.register(email.value.trim(), password.value, tenantName.value.trim(), inviteToken.value || undefined)
    router.replace('/dashboard')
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
